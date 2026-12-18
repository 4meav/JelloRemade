#!/usr/bin/env python3
"""Static mixin target checker for Jello (lane b5-port, MC1; see beta5/mc264/PLAN.md section 3).

Reads every `src/main/resources/*.mixins.json`, parses the source of each mixin class it lists and checks, against the
class files of one Minecraft version (plus Fabric API, Minecraft's libraries, the JDK and the add-on mods such as Sodium
for `@Pseudo` mixins), that every target class, method, field and `@At` target still exists with a matching descriptor.
Nothing is compiled or loaded: the jars are read with `zipfile` and a small class-file parser.

    py -3 tools/mc264/mixcheck.py                  # check against 26.4.1 (the default); exit 1 if anything is MISSING
    py -3 tools/mc264/mixcheck.py --mc 26.3        # check against 26.3 instead
    py -3 tools/mc264/mixcheck.py --only sodium    # only mixins whose file path contains "sodium"
    py -3 tools/mc264/mixcheck.py --json out.json  # also write every finding as JSON
    py -3 tools/mc264/mixcheck.py --jar extra.jar --jar @classpath.txt   # more jars (@file: a ;-separated list)
    py -3 tools/mc264/mixcheck.py --strict         # WARN findings fail too (exit 1)
    py -3 tools/mc264/mixcheck.py --list-jars      # print the jars it would read and stop
    py -3 tools/mc264/mixcheck.py --mc 26.3 --root D:/pre-port   # another checkout's src/main: the pre-port tree on 26.3
                                                                  # booted cleanly, so it must report nothing

Default jars for `--mc X` (all from the Gradle cache, nothing is downloaded): fabric-loom/X/minecraft-merged.jar, the
libraries listed in fabric-loom/X/mojang_minecraft_info.json, the newest fabric-api *+X jar (its nested modules), every
Modrinth jar whose fabric.mod.json names Minecraft X (Sodium, Lithium, ...; also from build/libs/mods and any
`--mods-dir`), Fabric Loader, and the JDK's lib/modules (`--jdk`).

What it checks:
  @Mixin        value / targets classes exist (@Pseudo: a missing class is a WARN; members are checked when present).
                Targets in the mod's own sources (remap = false capture mixins) get a name-only check.
  injectors     @Inject @Redirect @ModifyArg(s) @ModifyVariable @ModifyConstant @WrapOperation @WrapWithCondition
                @ModifyExpressionValue @ModifyReturnValue @WrapMethod @ModifyReceiver: every `method` selector (name,
                name(desc), Lowner;name(desc), name*, <init>, lambda$x$0, ...) matches a method declared in the target.
                AMBIGUOUS: a bare name that matches several overloads (Mixin takes all of them; listed for review).
  handlers      @Inject / @WrapMethod / @ModifyReturnValue handler parameters still fit the selected method (a bare
                name keeps matching after the target's descriptor changed; Mixin then rejects the handler at boot).
  @At, @Slice   INVOKE / FIELD / NEW targets exist on their owner (inherited members count); then the bytecode of the
                selected method(s) must really contain that call / field access / `new` / constant, with enough of them
                for `ordinal` (WARN otherwise: with require >= 1 the injector finds nothing and the game stops at boot;
                the candidates name the other methods of the class that do contain it, i.e. where the code moved).
  @Constant     (@ModifyConstant, @At("CONSTANT") args) the constant is in the method's bytecode (WARN).
  @Accessor     the field exists with the accessor's type;  @Invoker: the method exists with the invoker's descriptor.
  @Shadow       fields and methods exist in the target class itself, with the declared type / descriptor and static-ness.

Findings: MISSING (exit 1), WARN (exit 1 only with --strict), AMBIGUOUS (informational). Each lists the mixin
file:line, the annotation, the string and the nearest candidates (same name with other descriptors, else similar names).
Limits: source-level parsing (constants only from the same file), no refmap / MixinExtras expressions / regex selectors,
LOAD/STORE/JUMP points and @Local are not checked, other mods' mixins are not applied before the bytecode scan.
Standard library only.
"""
from __future__ import annotations

import argparse
import bisect
import difflib
import glob
import io
import json
import mmap
import os
import re
import struct
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CONFIG_GLOB = "src/main/resources/*.mixins.json"
GRADLE = Path(os.environ.get("GRADLE_USER_HOME") or (Path.home() / ".gradle"))
MODULES = GRADLE / "caches" / "modules-2" / "files-2.1"
LOOM = GRADLE / "caches" / "fabric-loom"

ACC_STATIC, ACC_BRIDGE, ACC_SYNTHETIC = 0x0008, 0x0040, 0x1000

# ==== class files ====================================================================================================


class FieldInfo:
    __slots__ = ("owner", "access", "name", "desc")

    def __init__(self, owner, access, name, desc):
        self.owner, self.access, self.name, self.desc = owner, access, name, desc


class MethodInfo:
    __slots__ = ("owner", "access", "name", "desc", "code", "_refs")

    def __init__(self, owner, access, name, desc, code):
        self.owner, self.access, self.name, self.desc, self.code, self._refs = owner, access, name, desc, code, None

    @property
    def sig(self):
        return self.name + self.desc


class ClassInfo:
    __slots__ = ("name", "access", "super", "interfaces", "fields", "methods", "cp", "source")

    def __init__(self, name, access, super_, interfaces, fields, methods, cp, source):
        self.name, self.access, self.super, self.interfaces = name, access, super_, interfaces
        self.fields, self.methods, self.cp, self.source = fields, methods, cp, source


def _u2(b, i):
    return (b[i] << 8) | b[i + 1]


def parse_class(data: bytes, source: str) -> ClassInfo:
    if data[:4] != b"\xca\xfe\xba\xbe":
        raise ValueError("not a class file")
    n = _u2(data, 8)
    pos = 10
    cp: list = [None] * n
    i = 1
    while i < n:
        tag = data[pos]
        if tag == 1:
            ln = _u2(data, pos + 1)
            cp[i] = data[pos + 3:pos + 3 + ln].decode("utf-8", "replace")
            pos += 3 + ln
        elif tag == 3:
            cp[i] = ("I", struct.unpack_from(">i", data, pos + 1)[0])
            pos += 5
        elif tag == 4:
            cp[i] = ("F", struct.unpack_from(">f", data, pos + 1)[0])
            pos += 5
        elif tag == 5:
            cp[i] = ("J", struct.unpack_from(">q", data, pos + 1)[0])
            pos += 9
            i += 1
        elif tag == 6:
            cp[i] = ("D", struct.unpack_from(">d", data, pos + 1)[0])
            pos += 9
            i += 1
        elif tag in (7, 8, 16, 19, 20):
            cp[i] = (tag, _u2(data, pos + 1))
            pos += 3
        elif tag in (9, 10, 11, 12, 17, 18):
            cp[i] = (tag, _u2(data, pos + 1), _u2(data, pos + 3))
            pos += 5
        elif tag == 15:
            cp[i] = (15, data[pos + 1], _u2(data, pos + 2))
            pos += 4
        else:
            raise ValueError(f"bad constant pool tag {tag}")
        i += 1

    def cname(idx):
        return cp[cp[idx][1]] if idx else None

    access, this, sup = _u2(data, pos), _u2(data, pos + 2), _u2(data, pos + 4)
    pos += 6
    name = cname(this)
    ni = _u2(data, pos)
    pos += 2
    interfaces = [cname(_u2(data, pos + 2 * k)) for k in range(ni)]
    pos += 2 * ni
    fields = []
    nf = _u2(data, pos)
    pos += 2
    for _ in range(nf):
        acc, nm, ds, na = _u2(data, pos), _u2(data, pos + 2), _u2(data, pos + 4), _u2(data, pos + 6)
        pos += 8
        for _ in range(na):
            pos += 6 + struct.unpack_from(">I", data, pos + 2)[0]
        fields.append(FieldInfo(name, acc, cp[nm], cp[ds]))
    methods = []
    nm_count = _u2(data, pos)
    pos += 2
    for _ in range(nm_count):
        acc, nm, ds, na = _u2(data, pos), _u2(data, pos + 2), _u2(data, pos + 4), _u2(data, pos + 6)
        pos += 8
        code = None
        for _ in range(na):
            an = _u2(data, pos)
            ln = struct.unpack_from(">I", data, pos + 2)[0]
            if cp[an] == "Code":
                clen = struct.unpack_from(">I", data, pos + 10)[0]
                code = bytes(data[pos + 14:pos + 14 + clen])
            pos += 6 + ln
        methods.append(MethodInfo(name, acc, cp[nm], cp[ds], code))
    return ClassInfo(name, access, cname(sup), interfaces, fields, methods, cp, source)


_OPLEN = [1] * 256
for _op in (0x10, 0x12, 0x15, 0x16, 0x17, 0x18, 0x19, 0x36, 0x37, 0x38, 0x39, 0x3A, 0xA9, 0xBC):
    _OPLEN[_op] = 2
for _op in (0x11, 0x13, 0x14, 0x84, *range(0x99, 0xA9), *range(0xB2, 0xB9), 0xBB, 0xBD, 0xC0, 0xC1, 0xC6, 0xC7):
    _OPLEN[_op] = 3
_OPLEN[0xC5] = 4
for _op in (0xB9, 0xBA, 0xC8, 0xC9):
    _OPLEN[_op] = 5


def code_refs(ci: ClassInfo, m: MethodInfo) -> list:
    """What a method's bytecode references, in order:
    ("invoke", owner, name, desc, opcode) / ("field", owner, name, desc, opcode) / ("new", class) / ("const", kind, value)
    with kind I (int), J (long), F (float), D (double), S (String), C (class), N (null)."""
    if m._refs is not None:
        return m._refs
    out: list = []
    code, cp = m.code or b"", ci.cp
    i, n = 0, len(code)
    while i < n:
        op = code[i]
        if op == 0xAA:  # tableswitch
            j = i + 1 + (-(i + 1)) % 4
            low, high = struct.unpack_from(">ii", code, j + 4)
            ln = (j - i) + 12 + 4 * (high - low + 1)
        elif op == 0xAB:  # lookupswitch
            j = i + 1 + (-(i + 1)) % 4
            ln = (j - i) + 8 + 8 * struct.unpack_from(">i", code, j + 4)[0]
        elif op == 0xC4:  # wide
            ln = 6 if code[i + 1] == 0x84 else 4
        else:
            ln = _OPLEN[op]
        if 0xB2 <= op <= 0xB9:
            ref = cp[_u2(code, i + 1)]
            nat = cp[ref[2]]
            out.append(("field" if op <= 0xB5 else "invoke", cp[cp[ref[1]][1]], cp[nat[1]], cp[nat[2]], op))
        elif op == 0xBB:
            out.append(("new", cp[cp[_u2(code, i + 1)][1]]))
        elif op == 0x01:
            out.append(("const", "N", None))
        elif 0x02 <= op <= 0x08:
            out.append(("const", "I", op - 3))
        elif op in (0x09, 0x0A):
            out.append(("const", "J", op - 9))
        elif 0x0B <= op <= 0x0D:
            out.append(("const", "F", float(op - 0x0B)))
        elif op in (0x0E, 0x0F):
            out.append(("const", "D", float(op - 0x0E)))
        elif op == 0x10:
            out.append(("const", "I", struct.unpack_from(">b", code, i + 1)[0]))
        elif op == 0x11:
            out.append(("const", "I", struct.unpack_from(">h", code, i + 1)[0]))
        elif op in (0x12, 0x13, 0x14):
            e = cp[code[i + 1] if op == 0x12 else _u2(code, i + 1)]
            if isinstance(e, tuple):
                if e[0] in ("I", "F", "J", "D"):
                    out.append(("const", e[0], e[1]))
                elif e[0] == 8:
                    out.append(("const", "S", cp[e[1]]))
                elif e[0] == 7:
                    out.append(("const", "C", cp[e[1]]))
        i += ln
    m._refs = out
    return out


class JImage:
    """The JDK's lib/modules (jimage) file: class names and uncompressed class bytes."""

    def __init__(self, path: Path):
        self.f = open(path, "rb")
        self.mm = mmap.mmap(self.f.fileno(), 0, access=mmap.ACCESS_READ)
        mm = self.mm
        e = "<" if struct.unpack_from("<I", mm, 0)[0] == 0xCAFEDADA else ">"
        _, _, _, _, tlen, lsize, ssize = struct.unpack_from(e + "IIIIIII", mm, 0)
        offsets_at = 28 + tlen * 4
        self.loc_at = offsets_at + tlen * 4
        self.str_at = self.loc_at + lsize
        self.base = self.str_at + ssize
        self.entries = {}
        for (o,) in struct.iter_unpack(e + "I", mm[offsets_at:offsets_at + tlen * 4]):
            pos, attrs = self.loc_at + o, {}
            while True:
                b = mm[pos]
                kind = b >> 3
                if kind == 0:
                    break
                ln = (b & 7) + 1
                attrs[kind] = int.from_bytes(mm[pos + 1:pos + 1 + ln], "big")
                pos += 1 + ln
            if self._str(attrs.get(4, 0)) != "class" or attrs.get(6, 0):  # not a class, or compressed: skip
                continue
            parent, base = self._str(attrs.get(2, 0)), self._str(attrs.get(3, 0))
            name = f"{parent}/{base}" if parent else base
            if base not in ("module-info", "package-info"):
                self.entries[name] = (attrs.get(5, 0), attrs.get(7, 0))

    def _str(self, off):
        start = self.str_at + off
        return self.mm[start:self.mm.find(b"\0", start)].decode("utf-8", "replace")

    def read(self, entry):
        off, size = entry
        return self.mm[self.base + off:self.base + off + size]


class ClassPath:
    def __init__(self):
        self.where: dict = {}  # internal name -> (reader, entry, label)
        self.cache: dict = {}
        self.jars: list = []  # (label, classes added)
        self.prefixes: set = set()
        self._simple = None

    def add_jar(self, path, label=None):
        try:
            zf = zipfile.ZipFile(path)
        except (OSError, zipfile.BadZipFile) as ex:
            print(f"mixcheck: cannot read {path}: {ex}", file=sys.stderr)
            return
        self._add_zip(zf, label or Path(path).name)

    def _add_zip(self, zf, label):
        count = 0
        for nm in zf.namelist():
            if nm.endswith(".class") and not nm.startswith("META-INF/"):
                cn = nm[:-6]
                if cn.rsplit("/", 1)[-1] in ("module-info", "package-info"):
                    continue
                if cn not in self.where:
                    self.where[cn] = (zf, nm, label)
                    count += 1
            elif nm.startswith("META-INF/jars/") and nm.endswith(".jar"):
                try:
                    inner = zipfile.ZipFile(io.BytesIO(zf.read(nm)))
                except zipfile.BadZipFile:
                    continue
                self._add_zip(inner, label + "!" + nm.rsplit("/", 1)[-1])
        self.jars.append((label, count))

    def add_jimage(self, jimg: JImage, label):
        count = 0
        for cn, entry in jimg.entries.items():
            if cn not in self.where:
                self.where[cn] = (jimg, entry, label)
                count += 1
        self.jars.append((label, count))

    def finish(self):
        self.prefixes = {"/".join(n.split("/")[:2]) for n in self.where}

    def has(self, name):
        return name in self.where

    def label(self, name):
        w = self.where.get(name)
        return w[2] if w else None

    def get(self, name) -> ClassInfo | None:
        if name in self.cache:
            return self.cache[name]
        w = self.where.get(name)
        ci = None
        if w:
            try:
                ci = parse_class(w[0].read(w[1]), w[2])
            except Exception as ex:  # noqa: BLE001 - a broken class file is reported as missing
                print(f"mixcheck: cannot parse {name} from {w[2]}: {ex}", file=sys.stderr)
        self.cache[name] = ci
        return ci

    def by_simple_name(self, simple):
        if self._simple is None:
            self._simple = {}
            for n in self.where:
                s = re.split(r"[/$]", n)[-1]
                self._simple.setdefault(s, []).append(n)
        return self._simple.get(simple, [])


# ==== Java source parsing ============================================================================================

_TOKEN = re.compile(r'''
    (?P<ws>[ \t\r\n\f]+)
  | (?P<lc>//[^\n]*)
  | (?P<bc>/\*.*?\*/)
  | (?P<tb>""".*?(?<!\\)""")
  | (?P<str>"(?:[^"\\\n]|\\.)*")
  | (?P<chr>'(?:[^'\\\n]|\\.)+')
  | (?P<num>0[xX][0-9a-fA-F_]+[lL]?|0[bB][01_]+[lL]?
            |(?:[0-9][0-9_]*(?:\.[0-9_]*)?|\.[0-9][0-9_]*)(?:[eE][+-]?[0-9]+)?[fFdDlL]?)
  | (?P<id>[A-Za-z_$À-￿][\w$À-￿]*)
  | (?P<op>\.\.\.|::|->|[{}()\[\];,.@=<>?!~:+\-*/&|^%])
  | (?P<other>.)
''', re.S | re.X)

EOF = ("eof", "", 0)
MODIFIERS = {"public", "protected", "private", "static", "abstract", "final", "native", "synchronized", "transient",
             "volatile", "strictfp", "default", "sealed"}
PRIMITIVES = {"void": "V", "boolean": "Z", "byte": "B", "char": "C", "short": "S", "int": "I", "long": "J",
              "float": "F", "double": "D"}
JAVA_LANG = {"String", "Object", "Integer", "Long", "Float", "Double", "Boolean", "Byte", "Short", "Character", "Math",
             "StrictMath", "Void", "Class", "Runnable", "Iterable", "Comparable", "Enum", "Record", "Number", "Thread",
             "System", "Throwable", "Exception", "RuntimeException", "Error", "StringBuilder", "CharSequence",
             "AutoCloseable", "Override", "Deprecated", "SuppressWarnings", "FunctionalInterface", "SafeVarargs",
             "IllegalStateException", "IllegalArgumentException", "UnsupportedOperationException", "AssertionError",
             "NullPointerException", "Cloneable", "ThreadLocal", "Process", "Runtime", "ClassLoader"}
OPCODES = {"GETSTATIC": 178, "PUTSTATIC": 179, "GETFIELD": 180, "PUTFIELD": 181, "INVOKEVIRTUAL": 182,
           "INVOKESPECIAL": 183, "INVOKESTATIC": 184, "INVOKEINTERFACE": 185}


class ParseError(Exception):
    pass


def tokenize(src: str) -> list:
    line_starts = [0] + [m.end() for m in re.finditer("\n", src)]
    toks = []
    for m in _TOKEN.finditer(src):
        kind = m.lastgroup
        if kind in ("ws", "lc", "bc"):
            continue
        toks.append((kind, m.group(), bisect.bisect_right(line_starts, m.start())))
    return toks


class JType:
    __slots__ = ("name", "dims")

    def __init__(self, name, dims=0):
        self.name, self.dims = name, dims

    def __repr__(self):
        return self.name + "[]" * self.dims


class JAnn:
    def __init__(self, name, args, line):
        self.name, self.args, self.line = name, args, line

    def __repr__(self):
        return f"@{self.name}{self.args}"


class Expr:
    def __init__(self, toks):
        self.toks = toks

    def __repr__(self):
        return " ".join(t[1] for t in self.toks)


class JParam:
    def __init__(self, anns, jtype, name):
        self.anns, self.type, self.name = anns, jtype, name


class JMember:
    def __init__(self, kind, anns, mods, jtype, name, line, params=None, tparams=None, init=None):
        self.kind, self.anns, self.mods, self.type, self.name, self.line = kind, anns, mods, jtype, name, line
        self.params, self.tparams, self.init = params or [], tparams or {}, init


class TypeDecl:
    def __init__(self, kind, name, line, anns, mods, tparams):
        self.kind, self.name, self.line, self.anns, self.mods, self.tparams = kind, name, line, anns, mods, tparams
        self.members: list = []
        self.nested: list = []
        self.internal = None

    def ann(self, name):
        return next((a for a in self.anns if a.name == name), None)


class JavaFile:
    def __init__(self):
        self.pkg = ""
        self.imports: list = []  # (dotted, static, on_demand)
        self.types: list = []


class Parser:
    def __init__(self, toks):
        self.t, self.i = toks, 0

    def peek(self, k=0):
        j = self.i + k
        return self.t[j] if j < len(self.t) else EOF

    def at(self, text, k=0):
        tok = self.peek(k)
        return tok[1] == text and tok[0] in ("op", "id")

    def next(self):
        tok = self.peek()
        if tok is EOF:
            raise ParseError("unexpected end of file")
        self.i += 1
        return tok

    def expect(self, text):
        tok = self.next()
        if tok[1] != text:
            raise ParseError(f"line {tok[2]}: expected {text!r}, found {tok[1]!r}")
        return tok

    def ident(self):
        tok = self.next()
        if tok[0] != "id":
            raise ParseError(f"line {tok[2]}: expected an identifier, found {tok[1]!r}")
        return tok

    def skip_balanced(self, open_, close):
        depth = 0
        while True:
            tok = self.next()
            if tok[0] == "op":
                if tok[1] == open_:
                    depth += 1
                elif tok[1] == close:
                    depth -= 1
                    if depth == 0:
                        return

    def skip_angle(self):
        self.skip_balanced("<", ">")

    def collect(self, stops):
        """Tokens up to (not including) one of `stops` at bracket depth 0."""
        out, depth = [], 0
        while True:
            tok = self.peek()
            if tok is EOF:
                raise ParseError("unexpected end of file")
            if tok[0] == "op":
                if depth == 0 and tok[1] in stops:
                    return out
                if tok[1] in "([{":
                    depth += 1
                elif tok[1] in ")]}":
                    depth -= 1
            out.append(self.next())

    # -- declarations --

    def compilation_unit(self) -> JavaFile:
        jf = JavaFile()
        while self.peek() is not EOF:
            if self.at("package"):
                self.next()
                jf.pkg = self.qualified()
                self.expect(";")
            elif self.at("import"):
                self.next()
                static = self.at("static")
                if static:
                    self.next()
                name = self.qualified(allow_star=True)
                self.expect(";")
                jf.imports.append((name.rstrip(".*"), static, name.endswith(".*")))
            elif self.at(";"):
                self.next()
            else:
                anns, mods = self.modifiers()
                if self.at_type_start():
                    jf.types.append(self.type_decl(anns, mods))
                elif self.peek() is not EOF:
                    self.next()
        return jf

    def qualified(self, allow_star=False):
        name = self.ident()[1]
        while self.at("."):
            self.next()
            if allow_star and self.at("*"):
                self.next()
                return name + ".*"
            name += "." + self.ident()[1]
        return name

    def modifiers(self):
        anns, mods = [], []
        while True:
            if self.at("@") and not self.at("interface", 1):
                anns.append(self.annotation())
            elif self.peek()[0] == "id" and self.peek()[1] in MODIFIERS:
                mods.append(self.next()[1])
            elif self.at("non") and self.at("-", 1) and self.at("sealed", 2):
                self.i += 3
                mods.append("non-sealed")
            else:
                return anns, mods

    def at_type_start(self):
        if self.at("class") or self.at("interface") or self.at("enum"):
            return True
        if self.at("@") and self.at("interface", 1):
            return True
        return self.at("record") and self.peek(1)[0] == "id" and (self.at("(", 2) or self.at("<", 2))

    def type_decl(self, anns, mods) -> TypeDecl:
        if self.at("@"):
            self.next()
        kind = self.next()[1]
        name_tok = self.ident()
        tparams = self.type_params() if self.at("<") else {}
        if kind == "record" and self.at("("):
            self.skip_balanced("(", ")")
        while not self.at("{"):
            self.next()
        td = TypeDecl(kind, name_tok[1], name_tok[2], anns, mods, tparams)
        self.body(td)
        return td

    def type_params(self):
        params = {}
        self.expect("<")
        while not self.at(">"):
            while self.at("@"):
                self.annotation()
            name = self.ident()[1]
            bound = None
            if self.at("extends"):
                self.next()
                bound = self.jtype()
                while self.at("&"):
                    self.next()
                    self.jtype()
            params[name] = bound
            if self.at(","):
                self.next()
        self.expect(">")
        return params

    def jtype(self) -> JType:
        while self.at("@"):
            self.annotation()
        if self.at("?"):
            raise ParseError(f"line {self.peek()[2]}: wildcard outside type arguments")
        name = self.ident()[1]
        if self.at("<"):
            self.skip_angle()
        while self.at(".") and (self.peek(1)[0] == "id" or self.at("@", 1)):
            self.next()
            while self.at("@"):  # Outer.@Nullable Inner
                self.annotation()
            name += "." + self.ident()[1]
            if self.at("<"):
                self.skip_angle()
        dims = 0
        while True:
            while self.at("@"):
                self.annotation()
            if self.at("[") and self.at("]", 1):
                self.next()
                self.next()
                dims += 1
            else:
                break
        if self.at("..."):
            self.next()
            dims += 1
        return JType(name, dims)

    def body(self, td: TypeDecl):
        self.expect("{")
        if td.kind == "enum":
            depth = 0
            while True:
                tok = self.peek()
                if tok is EOF:
                    raise ParseError("unexpected end of file in enum")
                if tok[0] == "op":
                    if depth == 0 and tok[1] == ";":
                        self.next()
                        break
                    if depth == 0 and tok[1] == "}":
                        break
                    if tok[1] in "([{":
                        depth += 1
                    elif tok[1] in ")]}":
                        depth -= 1
                self.next()
        while not self.at("}"):
            if self.peek() is EOF:
                raise ParseError(f"unexpected end of file in {td.name}")
            if self.at(";"):
                self.next()
                continue
            anns, mods = self.modifiers()
            if self.at("{"):
                self.skip_balanced("{", "}")
                continue
            if self.at_type_start():
                td.nested.append(self.type_decl(anns, mods))
                continue
            if self.peek()[1] == td.name and self.at("{", 1):  # compact record constructor
                self.next()
                self.skip_balanced("{", "}")
                continue
            tparams = self.type_params() if self.at("<") else {}
            if self.peek()[0] == "id" and self.at("(", 1):  # constructor
                name_tok, rtype = self.next(), None
            else:
                rtype = self.jtype()
                name_tok = self.ident()
            if self.at("("):
                params = self.params()
                while self.at("["):
                    self.next()
                    self.expect("]")
                    if rtype:
                        rtype.dims += 1
                while not (self.at("{") or self.at(";")):
                    self.next()
                if self.at("{"):
                    self.skip_balanced("{", "}")
                else:
                    self.next()
                td.members.append(JMember("ctor" if rtype is None else "method", anns, mods, rtype, name_tok[1],
                                          name_tok[2], params=params, tparams=tparams))
                continue
            while True:  # field declarators
                ftype = JType(rtype.name, rtype.dims)
                while self.at("["):
                    self.next()
                    self.expect("]")
                    ftype.dims += 1
                init = None
                if self.at("="):
                    self.next()
                    init = self.field_init()
                td.members.append(JMember("field", anns, mods, ftype, name_tok[1], name_tok[2], init=init))
                if self.at(","):
                    self.next()
                    name_tok = self.ident()
                    continue
                self.expect(";")
                break
        self.expect("}")

    def field_init(self):
        """Initializer tokens; a ',' only ends it when a new declarator (`name =`, `name,`, `name;`) follows."""
        out = []
        while True:
            part = self.collect((",", ";"))
            out.extend(part)
            nxt = self.peek(2)[1] if self.peek(2)[1] != "[" else self.peek(4)[1]  # `b = ..`, `b,`, `b;`, `b[] = ..`
            if self.at(",") and not (self.peek(1)[0] == "id" and nxt in ("=", ",", ";")):
                out.append(self.next())
                continue
            return out

    def params(self):
        self.expect("(")
        params = []
        while not self.at(")"):
            anns = []
            while True:
                if self.at("@"):
                    anns.append(self.annotation())
                elif self.at("final"):
                    self.next()
                else:
                    break
            jt = self.jtype()
            if self.at("this"):  # receiver parameter
                self.next()
            else:
                name = self.ident()[1]
                while self.at("["):
                    self.next()
                    self.expect("]")
                    jt.dims += 1
                params.append(JParam(anns, jt, name))
            if self.at(","):
                self.next()
        self.expect(")")
        return params

    def annotation(self) -> JAnn:
        at_tok = self.expect("@")
        name = self.ident()[1]
        while self.at(".") and self.peek(1)[0] == "id":
            self.next()
            name += "." + self.next()[1]
        args = {}
        if self.at("("):
            self.next()
            if not self.at(")"):
                if self.peek()[0] == "id" and self.at("=", 1):
                    while True:
                        key = self.ident()[1]
                        self.expect("=")
                        args[key] = self.elem_value()
                        if self.at(","):
                            self.next()
                            continue
                        break
                else:
                    args["value"] = self.elem_value()
            self.expect(")")
        return JAnn(name.rsplit(".", 1)[-1], args, at_tok[2])

    def elem_value(self):
        if self.at("@"):
            return self.annotation()
        if self.at("{"):
            self.next()
            items = []
            while not self.at("}"):
                items.append(self.elem_value())
                if self.at(","):
                    self.next()
            self.next()
            return items
        return Expr(self.collect((",", ")", "}")))


def parse_java(src: str) -> JavaFile:
    return Parser(tokenize(src)).compilation_unit()


# ==== annotation values ==============================================================================================


class ClassRef:
    def __init__(self, name, dims=0):
        self.name, self.dims = name, dims

    def __repr__(self):
        return self.name + "[]" * self.dims + ".class"


class Name:
    def __init__(self, text):
        self.text = text

    def __repr__(self):
        return self.text


class Unresolved:
    def __init__(self, text):
        self.text = text

    def __repr__(self):
        return f"<unresolved {self.text}>"


def unescape(s: str) -> str:
    out, i = [], 0
    while i < len(s):
        c = s[i]
        if c != "\\" or i + 1 >= len(s):
            out.append(c)
            i += 1
            continue
        d = s[i + 1]
        if d == "u":
            j = i + 1
            while j < len(s) and s[j] == "u":
                j += 1
            out.append(chr(int(s[j:j + 4], 16)))
            i = j + 4
        elif d in "01234567":
            m = re.match(r"[0-3]?[0-7]{1,2}", s[i + 1:])
            out.append(chr(int(m.group(), 8)))
            i += 1 + len(m.group())
        else:
            out.append({"n": "\n", "t": "\t", "b": "\b", "r": "\r", "f": "\f", "s": " "}.get(d, d))
            i += 2
    return "".join(out)


def parse_number(t: str):
    t = t.replace("_", "")
    low = t.lower()
    if low.startswith("0x"):
        is_long = low.endswith("l")
        v = int(low[2:].rstrip("l"), 16)
        if not is_long and v >= 2 ** 31:
            v -= 2 ** 32
        return v
    if low.startswith("0b"):
        return int(low[2:].rstrip("l"), 2)
    if low.endswith("l"):
        return int(low[:-1])
    if any(c in low for c in ".ef") or low.endswith("d"):
        return float(low.rstrip("fd"))
    if len(low) > 1 and low.startswith("0"):
        return int(low, 8)
    return int(low)


# ==== resolution =====================================================================================================


class World:
    """Everything the checker can see: the class path and the mod's own sources."""

    def __init__(self, cp: ClassPath, has_jdk: bool, root: Path):
        self.cp, self.has_jdk, self.root = cp, has_jdk, root
        self.src_root = root / "src" / "main" / "java"
        self.sources = {}  # top-level internal name -> path
        for p in self.src_root.rglob("*.java"):
            self.sources[p.relative_to(self.src_root).with_suffix("").as_posix()] = p
        self._parsed: dict = {}

    def parse_file(self, path: Path):
        if path not in self._parsed:
            try:
                jf = parse_java(path.read_text(encoding="utf-8", errors="replace"))
                pkg = jf.pkg.replace(".", "/")

                def name_all(td, prefix):
                    td.internal = prefix + td.name
                    for n in td.nested:
                        name_all(n, td.internal + "$")

                for td in jf.types:
                    name_all(td, f"{pkg}/" if pkg else "")
                self._parsed[path] = (jf, None)
            except ParseError as ex:
                self._parsed[path] = (None, str(ex))
        return self._parsed[path]

    def source_type(self, internal) -> TypeDecl | None:
        top = internal.split("$")[0]
        path = self.sources.get(top)
        if not path:
            return None
        jf, _ = self.parse_file(path)
        if not jf:
            return None
        stack = list(jf.types)
        while stack:
            td = stack.pop()
            if td.internal == internal:
                return td
            stack.extend(td.nested)
        return None

    def source_has(self, internal):
        if internal in self.sources:
            return True
        return "$" in internal and internal.split("$")[0] in self.sources and self.source_type(internal) is not None

    def exists(self, internal):
        return self.cp.has(internal) or self.source_has(internal)

    def qualified(self, dotted):
        """a.b.C.D -> a/b/C$D, checked against the index; else by convention (first capitalised part is the class)."""
        parts = dotted.split(".")
        for k in range(len(parts), 0, -1):
            cand = "/".join(parts[:k]) + "".join("$" + x for x in parts[k:])
            if self.exists(cand):
                return cand
        for k, s in enumerate(parts):
            if s[:1].isupper():
                return "/".join(parts[:k + 1]) + "".join("$" + x for x in parts[k + 1:])
        return "/".join(parts)

    def is_checkable_owner(self, internal):
        """Can a missing class with this name be reported as missing (is its library on the class path)?"""
        if internal.startswith(("java/", "javax/", "jdk/", "sun/")):
            return self.has_jdk
        return "/".join(internal.split("/")[:2]) in self.cp.prefixes


class Ctx:
    """Name resolution and constant evaluation inside one source file / type."""

    def __init__(self, world: World, jf: JavaFile, td: TypeDecl):
        self.world, self.jf, self.td = world, jf, td
        self.pkg = jf.pkg.replace(".", "/")
        self.single, self.on_demand = {}, []
        for name, static, star in jf.imports:
            if static:
                continue
            if star:
                self.on_demand.append(name)
            else:
                self.single[name.rsplit(".", 1)[-1]] = name
        self.local = {}

        def walk(t):
            self.local.setdefault(t.name, t.internal)
            for n in t.nested:
                walk(n)

        for t in jf.types:
            walk(t)
        self.consts = {m.name: m for m in td.members if m.kind == "field" and m.init is not None}
        self._evaluating: set = set()

    def resolve(self, dotted):
        first, _, rest = dotted.partition(".")
        tail = "".join("$" + x for x in rest.split(".")) if rest else ""
        w = self.world
        if first in self.local:
            return self.local[first] + tail
        if first in self.single:
            return w.qualified(self.single[first]) + tail
        cand = f"{self.pkg}/{first}" if self.pkg else first
        if w.exists(cand):
            return cand + tail
        for od in self.on_demand:
            for c in (od.replace(".", "/") + "/" + first, w.qualified(od) + "$" + first):
                if w.exists(c):
                    return c + tail
        if w.exists("java/lang/" + first) or first in JAVA_LANG:
            return "java/lang/" + first + tail
        if rest and first[:1].islower():
            return w.qualified(dotted)
        return None

    def type_desc(self, jt: JType | None, tparams: dict):
        if jt is None:
            return "V"
        if jt.name in PRIMITIVES:
            base = PRIMITIVES[jt.name]
        elif jt.name in tparams:
            bound = tparams[jt.name]
            if bound is None:
                base = "Ljava/lang/Object;"
            else:
                rest = {k: v for k, v in tparams.items() if k != jt.name}
                base = self.type_desc(JType(bound.name, bound.dims), rest)
                if base is None:
                    return None
        else:
            r = self.resolve(jt.name)
            if r is None:
                return None
            base = f"L{r};"
        return "[" * jt.dims + base

    def method_desc(self, m: JMember, extra_tparams: dict | None = None):
        tp = dict(self.td.tparams)
        tp.update(m.tparams)
        if extra_tparams:
            tp.update(extra_tparams)
        parts = [self.type_desc(p.type, tp) for p in m.params]
        ret = self.type_desc(m.type, tp)
        if ret is None or any(p is None for p in parts):
            return None
        return "(" + "".join(parts) + ")" + ret

    # -- constants --

    def value(self, v):
        if isinstance(v, list):
            return [self.value(x) for x in v]
        if isinstance(v, Expr):
            return self.eval_tokens(v.toks)
        return v

    def eval_tokens(self, toks):
        parts, cur, depth = [], [], 0
        for tok in toks:
            if tok[0] == "op" and tok[1] in "([{":
                depth += 1
            elif tok[0] == "op" and tok[1] in ")]}":
                depth -= 1
            if depth == 0 and tok[0] == "op" and tok[1] == "+" and cur:
                parts.append(cur)
                cur = []
            else:
                cur.append(tok)
        parts.append(cur)
        vals = [self.eval_atom(p) for p in parts]
        if len(vals) == 1:
            return vals[0]
        if any(isinstance(v, str) for v in vals) and all(isinstance(v, (str, int, float, bool)) for v in vals):
            return "".join(str(v) for v in vals)
        if all(isinstance(v, (int, float)) for v in vals):
            return sum(vals)
        return Unresolved(" ".join(t[1] for t in toks))

    def eval_atom(self, toks):
        while len(toks) >= 2 and toks[0][1] == "(" and toks[-1][1] == ")":
            toks = toks[1:-1]
        if not toks:
            return Unresolved("")
        texts = [t[1] for t in toks]
        if len(toks) == 1:
            kind, text, _ = toks[0]
            if kind == "str":
                return unescape(text[1:-1])
            if kind == "tb":
                return unescape(text[3:-3].lstrip(" \t").lstrip("\n"))
            if kind == "num":
                return parse_number(text)
            if kind == "chr":
                return unescape(text[1:-1])
            if kind == "id":
                if text in ("true", "false"):
                    return text == "true"
                return self.constant(text)
        if len(toks) == 2 and texts[0] in "-+" and toks[1][0] == "num":
            v = parse_number(texts[1])
            return -v if texts[0] == "-" else v
        if len(texts) >= 3 and texts[-2:] == [".", "class"]:
            body, dims = texts[:-2], 0
            while len(body) >= 2 and body[-2:] == ["[", "]"]:
                body, dims = body[:-2], dims + 1
            return ClassRef("".join(body), dims)
        if all((t[0] == "id") if k % 2 == 0 else (t[1] == ".") for k, t in enumerate(toks)) and len(toks) % 2 == 1:
            dotted = "".join(texts)
            if texts[0] == "Opcodes" and texts[-1] in OPCODES:
                return OPCODES[texts[-1]]
            if len(texts) == 3 and texts[0] == self.td.name:
                return self.constant(texts[2])
            return Name(dotted)
        return Unresolved(" ".join(texts))

    def constant(self, name):
        f = self.consts.get(name)
        if f is None or name in self._evaluating:
            return Name(name)
        self._evaluating.add(name)
        try:
            return self.eval_tokens(f.init)
        finally:
            self._evaluating.discard(name)

    def class_value(self, v):
        """A ClassRef or a "a.b.C$D" / "a/b/C" string -> internal name (None if it cannot be resolved)."""
        if isinstance(v, ClassRef):
            if v.dims or v.name in PRIMITIVES:
                return None
            return self.resolve(v.name)
        if isinstance(v, str):
            return v.strip().replace(".", "/")
        return None


# ==== selectors ======================================================================================================


class Sel:
    """A Mixin member selector (MemberInfo): Lowner;name(desc), owner.name, name:desc, name*, ..."""

    def __init__(self, text):
        self.text = text
        s = re.sub(r"\s+", "", text)
        self.owner = self.name = self.desc = self.quant = None
        self.regex = s.startswith("/") or s.startswith("@")
        if self.regex:
            return
        paren, colon = s.find("("), s.find(":")
        cuts = [x for x in (paren, colon) if x >= 0]
        cut = min(cuts) if cuts else len(s)
        semi = s.find(";")
        if s.startswith("L") and 0 <= semi < cut:
            self.owner, rest = s[1:semi], s[semi + 1:]
        else:
            dot = s[:cut].rfind(".")
            if dot >= 0:
                self.owner, rest = s[:dot].replace(".", "/"), s[dot + 1:]
            else:
                rest = s
        paren, colon = rest.find("("), rest.find(":")
        if paren >= 0:
            name, self.desc = rest[:paren], rest[paren:]
        elif colon >= 0:
            name, self.desc = rest[:colon], rest[colon + 1:]
        else:
            name = rest
        if self.owner is None and "/" in name:
            self.owner, name = name, ""
        m = re.match(r"^(.*?)(\*|\+|\{\d*,?\d*\})$", name)
        if m:
            name, self.quant = m.group(1), m.group(2)
        self.name = name

    def matches(self, name, desc):
        return (not self.name or self.name == name) and (self.desc is None or self.desc == desc)


# ==== findings =======================================================================================================


class Finding:
    def __init__(self, severity, config, file, line, mixin, target, annotation, string, message, candidates=()):
        self.severity, self.config, self.file, self.line = severity, config, file, line
        self.mixin, self.target, self.annotation, self.string = mixin, target, annotation, string
        self.message, self.candidates = message, list(candidates)

    def as_dict(self):
        return dict(self.__dict__)


INJECTORS = {"Inject", "Redirect", "ModifyArg", "ModifyArgs", "ModifyVariable", "ModifyConstant", "WrapOperation",
             "WrapWithCondition", "ModifyExpressionValue", "ModifyReturnValue", "WrapMethod", "ModifyReceiver"}
INVOKE_POINTS = {"INVOKE", "INVOKE_ASSIGN", "INVOKE_STRING"}
SUGAR = {"Local", "Share", "Cancellable"}  # MixinExtras handler parameters that are not part of the descriptor
CALLBACK_INFO = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;"
CALLBACK_INFO_RETURNABLE = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;"
OPERATION = "Lcom/llamalad7/mixinextras/injector/wrapoperation/Operation;"
CONSTANT_KEYS = {"nullValue": "N", "intValue": "I", "floatValue": "F", "longValue": "J", "doubleValue": "D",
                 "stringValue": "S", "classValue": "C"}


def as_list(v):
    if v is None:
        return []
    return v if isinstance(v, list) else [v]


def split_desc(desc):
    """(IFLa/B;[J)V -> (["I", "F", "La/B;", "[J"], "V")"""
    close = desc.index(")")
    return re.findall(r"\[*(?:[ZBCSIJFD]|L[^;]+;)", desc[1:close]), desc[close + 1:]


def pretty(descs):
    """["Lnet/minecraft/Foo$Bar;", "I", "[J"] -> "Foo$Bar, int, long[]" (for messages)."""
    names = {v: k for k, v in PRIMITIVES.items()}
    out = []
    for d in descs:
        dims = len(d) - len(d.lstrip("["))
        base = d[dims:]
        base = names.get(base) or re.split(r"/", base[1:-1])[-1]
        out.append(base + "[]" * dims)
    return ", ".join(out)


def f32(x):
    return struct.unpack(">f", struct.pack(">f", float(x)))[0]


def short(internal):
    return internal.rsplit("/", 1)[-1] if internal else "?"


class Checker:
    def __init__(self, world: World, verbose=False):
        self.world, self.cp, self.verbose = world, world.cp, verbose
        self.findings: list = []
        self.stats = {"configs": 0, "mixins": 0, "targets": 0, "checks": 0, "bytecode": 0, "skipped": 0}
        self.skipped: list = []

    # -- reporting helpers --

    def add(self, severity, annotation, string, message, candidates=(), line=None, target=None):
        c = self.cur
        self.findings.append(Finding(severity, c["config"], c["file"], line or c["line"], c["mixin"],
                                     target or c.get("target"), annotation, string, message, candidates))

    def skip(self, what):
        self.stats["skipped"] += 1
        if self.verbose:
            c = self.cur
            self.skipped.append(f"{c['file']}:{c['line']}  {what}")

    # -- candidates --

    def method_candidates(self, ci: ClassInfo, name, hierarchy=False, field=False):
        """Same name with other descriptors (in the class, or up its hierarchy); else similar names."""
        classes = self.hierarchy(ci.name) if hierarchy else [ci]
        out = []
        for c in classes:
            for m in (c.fields if field else c.methods):
                if m.name == name:
                    out.append(self.fmt_member(c, m, ci, field))
        if out or not name:
            return out[:8]
        names = {}
        for c in classes:
            if c.name.startswith("java/") and c is not ci:
                continue
            for m in (c.fields if field else c.methods):
                names.setdefault(m.name, []).append((c, m))
        for close in difflib.get_close_matches(name, list(names), n=4, cutoff=0.6):
            for c, m in names[close][:3]:
                out.append(self.fmt_member(c, m, ci, field))
        return out[:8]

    @staticmethod
    def fmt_member(c, m, base, field):
        where = "" if c is base else f"  (in {c.name})"
        flags = " [bridge]" if (not field and m.access & ACC_BRIDGE) else ""
        return f"{m.name}{':' if field else ''}{m.desc}{flags}{where}"

    def class_candidates(self, internal):
        simple = re.split(r"[/$]", internal)[-1]
        out = [n for n in self.cp.by_simple_name(simple) if n != internal]
        if not out:
            pkg = internal.rsplit("/", 1)[0]
            names = {re.split(r"[/$]", n)[-1]: n for n in self.cp.where if n.startswith(pkg + "/")}
            out = [names[c] for c in difflib.get_close_matches(simple, list(names), n=4, cutoff=0.75)]
        return out[:6]

    def hierarchy(self, name):
        out, seen, queue = [], set(), [name]
        while queue:
            c = queue.pop(0)
            if c in seen:
                continue
            seen.add(c)
            ci = self.cp.get(c)
            if ci is None:
                continue
            out.append(ci)
            if ci.super:
                queue.append(ci.super)
            queue.extend(ci.interfaces)
        return out

    def find_member(self, owner, name, desc, field=False):
        """Declared or inherited members of `owner` matching name/desc -> (found, classes that could not be read)."""
        found, unknown, seen, queue = [], [], set(), [owner]
        while queue:
            c = queue.pop(0)
            if c in seen:
                continue
            seen.add(c)
            ci = self.cp.get(c)
            if ci is None:
                if not self.world.source_has(c):
                    unknown.append(c)
                continue
            for m in (ci.fields if field else ci.methods):
                if (not name or m.name == name) and (desc is None or m.desc == desc):
                    found.append((ci, m))
            if found or name in ("<init>", "<clinit>"):
                break
            if ci.super:
                queue.append(ci.super)
            queue.extend(ci.interfaces)
        return found, unknown

    # -- configs and mixin classes --

    def run(self, configs, only=None):
        for cfg_path in configs:
            try:
                cfg = json.loads(cfg_path.read_text(encoding="utf-8"))
            except (OSError, ValueError) as ex:
                self.findings.append(Finding("MISSING", cfg_path.name, cfg_path.name, 0, "", None, "config", "",
                                             f"cannot read mixin config: {ex}"))
                continue
            self.stats["configs"] += 1
            pkg = cfg.get("package", "")
            require = (cfg.get("injectors") or {}).get("defaultRequire", 0)
            for side in ("mixins", "client", "server"):
                for entry in cfg.get(side) or []:
                    self.check_mixin(cfg_path.name, pkg, entry, require, only)

    def check_mixin(self, config, pkg, entry, default_require, only):
        dotted = f"{pkg}.{entry}" if pkg else entry
        top = dotted.split("$")[0]
        path = self.world.src_root / (top.replace(".", "/") + ".java")
        rel = path.relative_to(self.world.root).as_posix()
        if only and only.lower() not in rel.lower() and only.lower() not in dotted.lower():
            return
        self.stats["mixins"] += 1
        self.cur = {"config": config, "file": rel, "line": 0, "mixin": dotted}
        if not path.exists():
            self.add("MISSING", "config", entry, f"mixin class source not found: {rel}")
            return
        jf, err = self.world.parse_file(path)
        if jf is None:
            self.add("WARN", "parse", rel, f"could not parse the mixin source ({err}); nothing checked")
            return
        internal = dotted.replace(".", "/")
        td = self.world.source_type(internal)
        if td is None:
            self.add("MISSING", "config", entry, f"no type {short(internal)} in {rel}")
            return
        ctx = Ctx(self.world, jf, td)
        mixin_ann = td.ann("Mixin")
        self.cur["line"] = td.line
        if mixin_ann is None:
            self.add("MISSING", "@Mixin", short(internal), "class listed in the config has no @Mixin annotation")
            return
        self.cur["line"] = mixin_ann.line
        pseudo = td.ann("Pseudo") is not None
        targets = []
        for v in as_list(ctx.value(mixin_ann.args.get("value"))):
            t = ctx.class_value(v)
            if t is None:
                self.add("WARN", "@Mixin value", repr(v), "cannot resolve the target class literal")
            else:
                targets.append((t, repr(v)))
        for v in as_list(ctx.value(mixin_ann.args.get("targets"))):
            if isinstance(v, str):
                targets.append((v.strip().replace(".", "/"), v))
            else:
                self.add("WARN", "@Mixin targets", repr(v), "cannot evaluate the target string")
        for t, text in targets:
            self.stats["targets"] += 1
            self.stats["checks"] += 1
            self.cur["target"] = t
            self.cur["line"] = mixin_ann.line
            ci = self.cp.get(t)
            if ci is None:
                if self.world.source_has(t):
                    self.check_members(ctx, td, None, t, default_require)
                    continue
                sev = "WARN" if pseudo else "MISSING"
                note = " (@Pseudo: optional, its members are not checked)" if pseudo else ""
                self.add(sev, "@Mixin" + (" targets" if not text.endswith(".class") else ""), text,
                         f"target class {t} not found{note}", self.class_candidates(t))
                continue
            self.check_members(ctx, td, ci, t, default_require)

    def check_members(self, ctx: Ctx, td: TypeDecl, ci: ClassInfo | None, target: str, default_require):
        for m in td.members:
            for ann in m.anns:
                self.cur["line"] = ann.line
                try:
                    if ann.name in INJECTORS:
                        self.check_injector(ctx, m, ann, ci, target, default_require)
                    elif ann.name == "Shadow":
                        self.check_shadow(ctx, m, ann, ci, target)
                    elif ann.name in ("Accessor", "Invoker"):
                        self.check_accessor(ctx, m, ann, ci, target)
                    elif ann.name == "Overwrite":
                        self.check_overwrite(ctx, m, ann, ci, target)
                    elif ann.name == "Definition":
                        self.check_definition(ctx, ann, target)
                except Exception as ex:  # noqa: BLE001 - one odd annotation must not stop the run
                    self.add("WARN", f"@{ann.name}", m.name, f"checker error: {type(ex).__name__}: {ex}")

    # -- injectors --

    def check_injector(self, ctx: Ctx, m: JMember, ann: JAnn, ci, target, default_require):
        args = ann.args
        require = ctx.value(args.get("require"))
        require = require if isinstance(require, int) else default_require
        sels = []
        for v in as_list(ctx.value(args.get("method"))):
            if isinstance(v, str):
                sels.append(v)
            else:
                self.add("WARN", f"@{ann.name} method", repr(v), "cannot evaluate the method selector")
        for d in as_list(args.get("target")):
            if isinstance(d, JAnn) and d.name == "Desc":
                s = self.desc_selector(ctx, d)
                if s:
                    sels.append(s)
        methods = []
        for s in sels:
            self.stats["checks"] += 1
            sel = Sel(s)
            if sel.regex:
                self.skip(f"@{ann.name} method {s!r}: regex / id selectors are not checked")
                continue
            if ci is None:
                self.check_source_method(target, sel, f"@{ann.name} method", s)
                continue
            if sel.owner and sel.owner != ci.name:
                self.add("MISSING", f"@{ann.name} method", s, f"selector owner {sel.owner} is not the target {ci.name}")
                continue
            found = [x for x in ci.methods if sel.matches(x.name, x.desc)]
            if not found:
                msg = f"no method {sel.name or '*'}{sel.desc or ''} in {ci.name}"
                cands = self.method_candidates(ci, sel.name)
                inherited, _ = self.find_member(ci.super, sel.name, sel.desc) if ci.super and sel.name else ([], [])
                if inherited:
                    msg += f" (only inherited from {inherited[0][0].name}; injectors need a method declared in the target)"
                sev = "MISSING" if require != 0 else "WARN"
                self.add(sev, f"@{ann.name} method", s, msg + ("" if require else " [require = 0]"), cands)
                continue
            real = [x for x in found if not x.access & ACC_BRIDGE]
            if sel.desc is None and sel.quant is None and sel.name and len(real) > 1:
                self.add("AMBIGUOUS", f"@{ann.name} method", s,
                         f"bare name matches {len(real)} methods in {ci.name}; Mixin injects into all of them",
                         [x.sig for x in found])
            methods.extend(found)
            if ann.name in ("Inject", "WrapMethod", "ModifyReturnValue"):
                for x in real or found:
                    if self.check_handler(ctx, m, ann, ci, x, s):
                        break
        if ci is None:
            for at in self.ats(ctx, args):
                self.skip(f"@At in a mixin on the mod's own class {target}")
            return
        if not methods:
            return
        for role, at in self.ats(ctx, args):
            self.check_at(ctx, ci, methods, at, ann, require, role)
        if ann.name == "ModifyConstant":
            for c in as_list(args.get("constant")):
                if isinstance(c, JAnn):
                    self.check_constant_ann(ctx, ci, methods, c, ann, require)

    def check_handler(self, ctx: Ctx, m: JMember, ann: JAnn, ci: ClassInfo, tm: MethodInfo, sel_text):
        """The handler's parameters must fit the selected method: a bare-name selector still matches after the target's
        descriptor changed, and then Mixin rejects the handler at boot. True when a finding was added."""
        tp = dict(ctx.td.tparams)
        tp.update(m.tparams)
        params = [p for p in m.params if not any(a.name in SUGAR for a in p.anns)]
        got = [ctx.type_desc(p.type, tp) for p in params]
        ret = ctx.type_desc(m.type, tp)
        if ret is None or any(d is None for d in got):
            self.skip(f"@{ann.name} {m.name}: could not work out the handler descriptor")
            return False
        targs, tret = split_desc(tm.desc)
        self.stats["checks"] += 1
        if ann.name == "Inject":
            cb = CALLBACK_INFO if tret == "V" else CALLBACK_INFO_RETURNABLE
            n = len(targs)
            ok = ret == "V" and (got == [cb] or (got[:n] == targs and len(got) > n and got[n] == cb
                                                  and (len(got) == n + 1 or "locals" in ann.args)))
            expected = f"void ({pretty(targs + [cb])}) or void ({pretty([cb])})"
        elif ann.name == "WrapMethod":
            ok = got == targs + [OPERATION] and ret == tret
            expected = f"{pretty([tret])} ({pretty(targs + [OPERATION])})"
        else:  # ModifyReturnValue
            ok = tret != "V" and len(got) >= 1 and got[0] == tret and ret == tret
            expected = f"{pretty([tret])} ({pretty([tret])})"
        if ok:
            return False
        self.add("MISSING", f"@{ann.name} handler", f"{pretty([ret])} {m.name}({pretty(got)})",
                 f"handler does not fit {short(ci.name)}.{tm.sig} (selected by \"{sel_text}\"); expected {expected}, "
                 f"plus any @Local/@Share/@Cancellable parameters", line=m.line)
        return True

    def desc_selector(self, ctx: Ctx, d: JAnn):
        name = ctx.value(d.args.get("value"))
        if not isinstance(name, str):
            return None
        owner = ctx.class_value(ctx.value(d.args.get("owner"))) if "owner" in d.args else None
        args = [self.class_desc(ctx, ctx.value(a)) for a in as_list(d.args.get("args"))]
        ret = self.class_desc(ctx, ctx.value(d.args.get("ret"))) if "ret" in d.args else "V"
        if ret is None or any(a is None for a in args):
            return name
        return (f"L{owner};" if owner else "") + f"{name}({''.join(args)}){ret}"

    @staticmethod
    def class_desc(ctx: Ctx, v):
        if isinstance(v, ClassRef):
            if v.name in PRIMITIVES:
                return "[" * v.dims + PRIMITIVES[v.name]
            r = ctx.resolve(v.name)
            return "[" * v.dims + f"L{r};" if r else None
        return None

    def ats(self, ctx: Ctx, args):
        out = []
        for a in as_list(args.get("at")):
            if isinstance(a, JAnn):
                out.append(("at", a))
        for s in as_list(args.get("slice")):
            if isinstance(s, JAnn):
                for k in ("from", "to"):
                    a = s.args.get(k)
                    if isinstance(a, JAnn):
                        out.append((f"slice {k}", a))
        return out

    def check_source_method(self, target, sel: Sel, annotation, text):
        td = self.world.source_type(target)
        if td is None:
            return
        names = {"<init>" if x.kind == "ctor" else x.name for x in td.members if x.kind in ("method", "ctor")}
        names.add("<init>")
        if sel.name and sel.name not in names and not sel.name.startswith("lambda$"):
            self.add("MISSING", annotation, text, f"no method {sel.name} in the mod's own class {target}",
                     difflib.get_close_matches(sel.name, list(names), n=4, cutoff=0.6))

    def check_at(self, ctx: Ctx, ci: ClassInfo, methods, at: JAnn, ann: JAnn, require, role):
        a = at.args
        point = ctx.value(a.get("value"))
        if not isinstance(point, str):
            return
        kind = point.upper()
        target = ctx.value(a.get("target"))
        if isinstance(a.get("target"), JAnn):
            target = self.desc_selector(ctx, a["target"])
        ordinal = ctx.value(a.get("ordinal"))
        ordinal = ordinal if isinstance(ordinal, int) else -1
        opcode = ctx.value(a.get("opcode"))
        opcode = opcode if isinstance(opcode, int) else -1
        label = f"@At {point}" + (f" ({role})" if role != "at" else "")
        line = at.line
        if kind in INVOKE_POINTS or kind == "FIELD" or kind == "NEW":
            if not isinstance(target, str):
                if target is not None:
                    self.add("WARN", label, repr(target), "cannot evaluate the @At target", line=line)
                return
            self.stats["checks"] += 1
            if kind == "NEW":
                self.check_new(ci, methods, target, ordinal, label, line, require)
            else:
                self.check_ref(ci, methods, target, kind, ordinal, opcode, label, line, require)
        elif kind == "CONSTANT":
            for arg in as_list(ctx.value(a.get("args"))):
                if isinstance(arg, str) and "=" in arg:
                    key, _, val = arg.partition("=")
                    if key.strip() in CONSTANT_KEYS:
                        self.stats["checks"] += 1
                        self.check_constant(ci, methods, CONSTANT_KEYS[key.strip()], val.strip(), ordinal,
                                            f"{label} args", arg, line, require)

    def check_ref(self, ci, methods, target, kind, ordinal, opcode, label, line, require):
        sel = Sel(target)
        is_field = kind == "FIELD"
        if sel.regex:
            self.skip(f"{label} {target!r}: regex selector")
            return
        if sel.owner and not sel.owner.startswith("["):
            if not self.static_member_check(sel, is_field, label, target, line):
                return
        kind_ = "field" if is_field else "invoke"

        def pred(r):
            return r[0] == kind_ and (sel.owner is None or r[1] == sel.owner) and (not sel.name or r[2] == sel.name) \
                and (sel.desc is None or r[3] == sel.desc) and (opcode < 0 or r[4] == opcode)

        def near(r):
            if r[0] == kind_ and sel.name and r[2] == sel.name:
                return f"{r[1]}.{r[2]}{':' if is_field else ''}{r[3]}" + (f" (opcode {r[4]})" if is_field else "")
            return None

        self.scan(ci, methods, pred, near, ordinal, label, target, line, require,
                  "field access" if is_field else "call")

    def static_member_check(self, sel: Sel, is_field, label, target, line):
        """Owner and member exist (inherited members count). False when the bytecode check is pointless."""
        owner_ci = self.cp.get(sel.owner)
        if owner_ci is None:
            if self.world.source_has(sel.owner):
                return True
            if not self.world.is_checkable_owner(sel.owner):
                self.skip(f"{label} {target!r}: owner {sel.owner} is not on the class path")
                return True
            self.add("MISSING", label, target, f"owner class {sel.owner} not found", self.class_candidates(sel.owner),
                     line=line)
            return False
        if not sel.name:
            return True
        found, unknown = self.find_member(sel.owner, sel.name, sel.desc, field=is_field)
        if found:
            return True
        what = "field" if is_field else "method"
        cands = self.method_candidates(owner_ci, sel.name, hierarchy=True, field=is_field)
        if unknown:
            self.add("WARN", label, target, f"{what} {sel.name}{sel.desc or ''} not found in {sel.owner} or the "
                     f"readable part of its hierarchy (could not read {', '.join(unknown[:3])})", cands, line=line)
            return True
        self.add("MISSING", label, target, f"no {what} {sel.name}{(':' if is_field else '') + (sel.desc or '')} "
                 f"in {sel.owner} or its supertypes", cands, line=line)
        return False

    def check_new(self, ci, methods, target, ordinal, label, line, require):
        t = re.sub(r"\s+", "", target)
        desc = None
        if t.startswith("("):
            close = t.index(")")
            ret = t[close + 1:]
            owner = ret[1:-1] if ret.startswith("L") and ret.endswith(";") else ret
            desc = t[:close + 1] + "V"
        else:
            sel = Sel(t)
            owner = sel.owner or sel.name
            if sel.name == "<init>" and sel.desc:
                desc = sel.desc
        if not owner:
            return
        owner_ci = self.cp.get(owner)
        if owner_ci is None:
            if not self.world.source_has(owner):
                if self.world.is_checkable_owner(owner):
                    self.add("MISSING", label, target, f"class {owner} not found", self.class_candidates(owner),
                             line=line)
                    return
                self.skip(f"{label} {target!r}: {owner} is not on the class path")
        elif desc and not any(x.name == "<init>" and x.desc == desc for x in owner_ci.methods):
            self.add("MISSING", label, target, f"no constructor {desc} in {owner}",
                     [x.sig for x in owner_ci.methods if x.name == "<init>"], line=line)
            return
        if desc:  # count the constructor calls: `new X` is followed by invokespecial X.<init>(desc)
            def pred(r):
                return r[0] == "invoke" and r[1] == owner and r[2] == "<init>" and r[3] == desc
        else:
            def pred(r):
                return r[0] == "new" and r[1] == owner
        self.scan(ci, methods, pred, None, ordinal, label, target, line, require, "`new`")

    def scan(self, ci: ClassInfo, methods, pred, near, ordinal, label, target, line, require, what):
        """Count bytecode references matching `pred` in the selected methods; WARN when the injector would find none.
        The hints name the same member with another owner/descriptor, and other methods of the class that do match
        (the code moved)."""
        with_code = [x for x in methods if x.code]
        if not with_code:
            return
        self.stats["bytecode"] += 1
        counts, hints = [], {}
        for x in with_code:
            n = 0
            for r in code_refs(ci, x):
                if pred(r):
                    n += 1
                elif near:
                    k = near(r)
                    if k:
                        hints[k] = hints.get(k, 0) + 1
            counts.append(n)
        hits = sum(1 for n in counts if n > ordinal) if ordinal >= 0 else sum(counts)
        if hits:
            return
        where = ", ".join(x.sig for x in with_code[:3]) + (" ..." if len(with_code) > 3 else "")
        if any(counts) and ordinal >= 0:
            msg = f"ordinal = {ordinal} but {where} has only {max(counts)} matching {what}(s)"
        else:
            msg = f"no matching {what} in {where}"
        if require == 0:
            self.skip(f"{label} {target!r}: {msg} [require = 0]")
            return
        cands = [f"{k}  (x{v} in the selected method)" for k, v in sorted(hints.items())][:6]
        chosen = {id(x) for x in with_code}
        for x in ci.methods:
            if id(x) in chosen or not x.code:
                continue
            n = sum(1 for r in code_refs(ci, x) if pred(r))
            if n:
                cands.append(f"found in {x.sig}  (x{n})")
        self.add("WARN", label, target, msg + " (the injector would find no target)", cands[:10], line=line)

    # -- constants --

    def check_constant_ann(self, ctx: Ctx, ci, methods, c: JAnn, ann: JAnn, require):
        ordinal = ctx.value(c.args.get("ordinal"))
        ordinal = ordinal if isinstance(ordinal, int) else -1
        if ctx.value(c.args.get("expandZeroConditions")):
            return
        for key, kind in CONSTANT_KEYS.items():
            if key in c.args:
                v = ctx.value(c.args[key])
                if kind == "C":
                    v = ctx.class_value(v)
                self.stats["checks"] += 1
                self.check_constant(ci, methods, kind, v, ordinal, f"@{ann.name} @Constant", f"{key} = {v!r}",
                                    c.line, require)

    def check_constant(self, ci, methods, kind, value, ordinal, label, text, line, require):
        try:
            if kind == "I" or kind == "J":
                want = parse_number(value) if isinstance(value, str) else int(value)
            elif kind == "F":
                want = f32(parse_number(value) if isinstance(value, str) else value)
            elif kind == "D":
                want = float(parse_number(value) if isinstance(value, str) else value)
            elif kind == "C":
                want = value.replace(".", "/") if isinstance(value, str) else value
            else:
                want = value
        except (ValueError, TypeError):
            self.skip(f"{label} {text!r}: cannot read the constant")
            return

        def pred(r):
            if r[0] != "const" or r[1] != kind:
                return False
            return kind == "N" or (f32(r[2]) if kind == "F" else r[2]) == want

        self.scan(ci, methods, pred, None, ordinal, label, text, line, require, "constant")

    # -- shadows, accessors, invokers, overwrites --

    def check_shadow(self, ctx: Ctx, m: JMember, ann: JAnn, ci, target):
        if m.kind not in ("field", "method"):
            return
        self.stats["checks"] += 1
        prefix = ctx.value(ann.args.get("prefix"))
        prefix = prefix if isinstance(prefix, str) else "shadow$"
        name = m.name[len(prefix):] if m.name.startswith(prefix) else m.name
        names = [name] + [a for a in as_list(ctx.value(ann.args.get("aliases"))) if isinstance(a, str)]
        is_field = m.kind == "field"
        label = "@Shadow " + ("field" if is_field else "method")
        if ci is None:
            td = self.world.source_type(target)
            if td and not any(x.name in names for x in td.members):
                self.add("MISSING", label, name, f"no member {name} in the mod's own class {target}")
            return
        desc = ctx.type_desc(m.type, ctx.td.tparams) if is_field else ctx.method_desc(m)
        pool = ci.fields if is_field else ci.methods
        named = [x for x in pool if x.name in names]
        shown = f"{name}{(':' if is_field else '') + desc if desc else ''}"
        if not named:
            msg = f"no {'field' if is_field else 'method'} {name} in {ci.name}"
            if ci.super:
                inh, _ = self.find_member(ci.super, name, None, field=is_field)
                if inh:
                    msg += f" (it is declared in {inh[0][0].name}; @Shadow only sees the target class itself)"
            self.add("MISSING", label, shown, msg, self.method_candidates(ci, name, field=is_field))
            return
        if desc is None:
            self.skip(f"{label} {name}: could not work out the descriptor; name found")
            return
        exact = [x for x in named if x.desc == desc]
        if not exact:
            self.add("MISSING", label, shown, f"{name} in {ci.name} has another "
                     f"{'type' if is_field else 'descriptor'}", [self.fmt_member(ci, x, ci, is_field) for x in named])
            return
        if ("static" in m.mods) != bool(exact[0].access & ACC_STATIC):
            self.add("MISSING", label, shown, f"static modifier differs from {ci.name}.{name}")

    def check_accessor(self, ctx: Ctx, m: JMember, ann: JAnn, ci, target):
        if m.kind != "method":
            return
        self.stats["checks"] += 1
        is_invoker = ann.name == "Invoker"
        label = f"@{ann.name}"
        explicit = ctx.value(ann.args.get("value"))
        name = explicit if isinstance(explicit, str) and explicit else None
        ctor = False
        if name is None:
            mt = re.match(r"^(call|invoke|new|create)([A-Z].*)$" if is_invoker else r"^(get|is|set)([A-Z].*)$",
                          m.name)
            if not mt:
                self.add("MISSING", label, m.name, "cannot infer the target name from the method name; "
                         "give it explicitly")
                return
            rest = mt.group(2)
            name = rest if rest.isupper() else rest[0].lower() + rest[1:]
            if is_invoker and mt.group(1) in ("new", "create"):
                ret = ctx.type_desc(m.type, ctx.td.tparams)
                if ret == f"L{target};":
                    name, ctor = "<init>", True
        if name == "<init>":
            ctor = True
        if ci is None:
            td = self.world.source_type(target)
            if td and not ctor and not any(x.name == name for x in td.members):
                self.add("MISSING", label, name, f"no member {name} in the mod's own class {target}")
            return
        if is_invoker:
            desc = ctx.method_desc(m)
            if desc and ctor:
                desc = desc[:desc.index(")") + 1] + "V"
            pool, kind = ci.methods, "method"
        else:
            setter = (m.type is None or m.type.name == "void") and len(m.params) == 1
            ftype = m.params[0].type if setter else m.type
            tp = dict(ctx.td.tparams)
            tp.update(m.tparams)
            desc = ctx.type_desc(ftype, tp)
            pool, kind = ci.fields, "field"
        shown = f"{name}{(':' if kind == 'field' else '') + desc if desc else ''}"
        typed = [x for x in pool if desc is None or x.desc == desc]
        exact = [x for x in typed if x.name == name]
        loose = [x for x in typed if x.name.lower() == name.lower()]
        if exact or len(loose) == 1:
            hit = (exact or loose)[0]
            if "static" in m.mods and not hit.access & ACC_STATIC and hit.name != "<init>":  # ctor invokers are static
                self.add("MISSING", label, shown, f"static {label} for the non-static {kind} {ci.name}.{hit.name}")
            return
        named = [x for x in pool if x.name == name]
        if named:
            self.add("MISSING", label, shown, f"{kind} {name} in {ci.name} has another "
                     f"{'type' if kind == 'field' else 'descriptor'}",
                     [self.fmt_member(ci, x, ci, kind == "field") for x in named])
        else:
            msg = f"no {kind} {name} in {ci.name}"
            if ci.super:
                inh, _ = self.find_member(ci.super, name, None, field=kind == "field")
                if inh:
                    msg += f" (it is declared in {inh[0][0].name}; accessors only see the target class itself)"
            self.add("MISSING", label, shown, msg, self.method_candidates(ci, name, field=kind == "field"))

    def check_overwrite(self, ctx: Ctx, m: JMember, ann: JAnn, ci, target):
        if m.kind != "method" or ci is None:
            return
        self.stats["checks"] += 1
        desc = ctx.method_desc(m)
        if not any(x.name == m.name and (desc is None or x.desc == desc) for x in ci.methods):
            self.add("MISSING", "@Overwrite", m.name + (desc or ""), f"no method {m.name}{desc or ''} in {ci.name}",
                     self.method_candidates(ci, m.name))

    def check_definition(self, ctx: Ctx, ann: JAnn, target):
        for key, is_field in (("method", False), ("field", True)):
            for v in as_list(ctx.value(ann.args.get(key))):
                if isinstance(v, str):
                    sel = Sel(v)
                    if sel.owner:
                        self.stats["checks"] += 1
                        self.static_member_check(sel, is_field, f"@Definition {key}", v, ann.line)


# ==== jars ===========================================================================================================


def version_key(v: str):
    return [int(x) if x.isdigit() else x for x in re.split(r"[.+\-]", v)]


def mc_matches(meta: dict, mc: str) -> bool:
    key = ".".join(mc.split(".")[:2])

    def ok(v):
        return v == key or v.startswith(key + ".")

    version = str(meta.get("version", ""))
    if any(ok(v) for v in re.findall(r"(?:mc|\+|-)(\d+\.\d+(?:\.\d+)?)", version)):
        return True
    dep = (meta.get("depends") or {}).get("minecraft")
    deps = dep if isinstance(dep, list) else [dep] if dep else []
    return any(ok(v) for d in deps for v in re.findall(r"\d+\.\d+(?:\.\d+|\.x)?", str(d)))


def default_jars(mc: str, mods_dirs=()) -> list:
    """[(label, path)] for Minecraft `mc` from the Gradle cache (mods also from `mods_dirs`)."""
    out = []
    merged = LOOM / mc / "minecraft-merged.jar"
    if merged.exists():
        out.append((f"minecraft {mc}", merged))
    info = LOOM / mc / "mojang_minecraft_info.json"
    if info.exists():
        for lib in json.loads(info.read_text(encoding="utf-8")).get("libraries", []):
            parts = lib.get("name", "").split(":")
            if len(parts) != 3:
                continue
            g, a, v = parts
            hits = glob.glob(str(MODULES / g / a / v / "*" / f"{a}-{v}.jar"))
            if hits:
                out.append((f"{a}-{v}", Path(hits[0])))
    fapi = [Path(p) for p in glob.glob(str(MODULES / "net.fabricmc.fabric-api" / "fabric-api" / f"*+{mc}" / "*" / "*.jar"))
            if not p.endswith("-sources.jar")]
    if fapi:
        best = max(fapi, key=lambda p: version_key(p.parent.parent.name))
        out.append((f"fabric-api {best.parent.parent.name}", best))
    loaders = [Path(p) for p in glob.glob(str(MODULES / "net.fabricmc" / "fabric-loader" / "*" / "*" / "fabric-loader-*.jar"))
               if not p.endswith("-sources.jar")]
    if loaders:  # net/fabricmc/loader and net/fabricmc/api owners
        best = max(loaders, key=lambda p: version_key(p.parent.parent.name))
        out.append((f"fabric-loader {best.parent.parent.name}", best))
    mods = {}
    mod_jars = glob.glob(str(MODULES / "maven.modrinth" / "*" / "*" / "*" / "*.jar"))
    for d in mods_dirs:
        mod_jars += glob.glob(str(Path(d) / "*.jar"))
    for p in mod_jars:
        try:
            with zipfile.ZipFile(p) as zf:
                meta = json.loads(zf.read("fabric.mod.json").decode("utf-8", "replace"), strict=False)
        except (KeyError, OSError, ValueError, zipfile.BadZipFile):
            continue
        if not mc_matches(meta, mc):
            continue
        mid, ver = meta.get("id", p), str(meta.get("version", ""))
        if mid not in mods or version_key(ver) > version_key(mods[mid][0]):
            mods[mid] = (ver, Path(p))
    for mid, (ver, p) in sorted(mods.items()):
        out.append((f"{mid} {ver}", p))
    return out


def find_jdk(explicit):
    if explicit:
        return None if explicit.lower() == "none" else Path(explicit)
    cands = []
    if os.environ.get("JAVA_HOME"):
        cands.append(Path(os.environ["JAVA_HOME"]))
    pats = [str(Path.home() / ".jdks" / "*")]
    for drive in ("C:", "D:"):
        pats += [f"{drive}/Program Files/*/jdk-*", f"{drive}/Program Files/Java/*", f"{drive}/Program Files/*/*jdk*"]
    for pat in pats:
        cands += [Path(p) for p in glob.glob(pat)]
    best, best_v = None, None
    for c in cands:
        mod = c / "lib" / "modules"
        rel = c / "release"
        if not mod.exists():
            continue
        m = re.search(r'JAVA_VERSION="(\d+)', rel.read_text(errors="replace")) if rel.exists() else None
        major = int(m.group(1)) if m else 0
        score = (major == 25, major)  # Minecraft 26 runs on Java 25
        if best is None or score > best_v:
            best, best_v = c, score
    return best


def build_classpath(args) -> tuple:
    cp = ClassPath()
    mods_dirs = list(args.mods_dir or []) + [str(Path(args.root) / "build" / "libs" / "mods")]
    jars = default_jars(args.mc, mods_dirs) if not args.no_default_jars else []
    for spec in args.jar or []:
        if spec.startswith("@"):
            text = Path(spec[1:]).read_text(encoding="utf-8", errors="replace")
            for p in re.split(r"[;\r\n]+", text):
                if p.strip():
                    jars.append((Path(p.strip()).name, Path(p.strip())))
        else:
            for p in spec.split(";"):
                if p.strip():
                    jars.append((Path(p.strip()).name, Path(p.strip())))
    if not any(lbl.startswith("minecraft ") for lbl, _ in jars) and not args.no_default_jars:
        sys.exit(f"mixcheck: no {LOOM / args.mc / 'minecraft-merged.jar'} (run a Gradle build for {args.mc} once)")
    jdk = find_jdk(args.jdk)
    if args.list_jars:
        for lbl, p in jars:
            print(f"{lbl:50} {p}")
        print(f"{'JDK':50} {jdk / 'lib' / 'modules' if jdk else '(none)'}")
        sys.exit(0)
    for lbl, p in jars:
        cp.add_jar(p, lbl)
    has_jdk = False
    if jdk:
        try:
            cp.add_jimage(JImage(jdk / "lib" / "modules"), f"JDK {jdk.name}")
            has_jdk = True
        except (OSError, ValueError, struct.error) as ex:
            print(f"mixcheck: cannot read the JDK at {jdk}: {ex}", file=sys.stderr)
    cp.finish()
    return cp, has_jdk


# ==== main ===========================================================================================================


def report(checker: Checker, args, cp: ClassPath):
    order = {"MISSING": 0, "WARN": 1, "AMBIGUOUS": 2}
    shown = [f for f in checker.findings if args.ambiguous or f.severity != "AMBIGUOUS"]
    by_cfg: dict = {}
    for f in shown:
        by_cfg.setdefault(f.config, {}).setdefault((f.file, f.mixin), []).append(f)
    out = []
    jar_count = len(cp.jars)
    out.append(f"mixcheck: Minecraft {args.mc}  ({jar_count} jars/modules, {len(cp.where)} classes)")
    for cfg in sorted(by_cfg):
        out.append("")
        out.append(f"== {cfg}")
        for (file, mixin), fs in sorted(by_cfg[cfg].items()):
            targets = sorted({f.target for f in fs if f.target})
            out.append(f"  {mixin}  -> {', '.join(targets) if targets else '?'}")
            for f in sorted(fs, key=lambda f: (order.get(f.severity, 9), f.line)):
                out.append(f"    {f.severity:9} {f.file}:{f.line}  {f.annotation} \"{f.string}\"")
                out.append(f"              {f.message}")
                if f.candidates:
                    out.append(f"              candidates: {f.candidates[0]}")
                    for c in f.candidates[1:]:
                        out.append(f"                          {c}")
    if checker.skipped:
        out.append("")
        out.append("== not checked")
        out.extend("  " + s for s in checker.skipped)
    counts = {k: sum(1 for f in checker.findings if f.severity == k) for k in order}
    s = checker.stats
    out.append("")
    out.append(f"Summary ({args.mc}): MISSING {counts['MISSING']}, WARN {counts['WARN']}, AMBIGUOUS {counts['AMBIGUOUS']}"
               f"  |  {s['configs']} configs, {s['mixins']} mixins, {s['targets']} targets, {s['checks']} checks "
               f"({s['bytecode']} in bytecode), {s['skipped']} not checkable")
    print("\n".join(out))
    return counts


def main(argv=None):
    ap = argparse.ArgumentParser(description="Check every mixin target against a Minecraft version's jars.")
    ap.add_argument("--mc", default="26.4.1", help="Minecraft version (default 26.4.1)")
    ap.add_argument("--jar", action="append", help="extra jar, ;-separated list, or @file with such a list")
    ap.add_argument("--mods-dir", action="append", help="also take mod jars for --mc from this folder (default: the "
                    "Modrinth Gradle cache and build/libs/mods); the newest jar of each mod id wins")
    ap.add_argument("--no-default-jars", action="store_true", help="read only the --jar jars")
    ap.add_argument("--jdk", help="JDK home whose lib/modules to read (default: a Java 25 JDK found on disk; 'none')")
    ap.add_argument("--root", default=str(ROOT), help="checkout whose src/main to check (default: this one)")
    ap.add_argument("--configs", default=CONFIG_GLOB, help=f"mixin config glob under --root (default {CONFIG_GLOB})")
    ap.add_argument("--only", help="only mixins whose file path or class name contains this")
    ap.add_argument("--json", help="write the findings to this JSON file")
    ap.add_argument("--strict", action="store_true", help="exit 1 on WARN findings too")
    ap.add_argument("--no-ambiguous", dest="ambiguous", action="store_false", help="hide AMBIGUOUS findings")
    ap.add_argument("--list-jars", action="store_true", help="print the jars that would be read and exit")
    ap.add_argument("-v", "--verbose", action="store_true", help="also list what could not be checked")
    args = ap.parse_args(argv)

    cp, has_jdk = build_classpath(args)
    root = Path(args.root).resolve()
    world = World(cp, has_jdk, root)
    checker = Checker(world, args.verbose)
    configs = sorted(root.glob(args.configs))
    if not configs:
        sys.exit(f"mixcheck: no mixin configs match {args.configs}")
    checker.run(configs, args.only)
    counts = report(checker, args, cp)
    if args.json:
        Path(args.json).parent.mkdir(parents=True, exist_ok=True)
        Path(args.json).write_text(json.dumps({
            "mc": args.mc,
            "jars": [{"label": lbl, "classes": n} for lbl, n in cp.jars],
            "stats": checker.stats,
            "counts": counts,
            "findings": [f.as_dict() for f in checker.findings],
            "not_checked": checker.skipped,
        }, indent=2), encoding="utf-8")
    failed = counts["MISSING"] or (args.strict and counts["WARN"])
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
