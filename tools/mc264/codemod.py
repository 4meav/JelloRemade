#!/usr/bin/env python3
"""Minecraft 26.3 -> 26.4.1 codemod for Jello (lane b5-port, MC1; see beta5/mc264/PLAN.md section 3).

Re-runnable and idempotent: it rewrites only 26.3-style code, so running it again on ported code changes nothing. Lanes
that keep writing 26.3 code on their branches merge after the port; the integrator (or the lane) runs this after
`git merge main` and then fixes what the compiler still reports by hand.

    py -3 tools/mc264/codemod.py            # rewrite src/main, src/test and src/examplePlugin in place
    py -3 tools/mc264/codemod.py --check    # report what would change, exit 1 if anything would
    py -3 tools/mc264/codemod.py --verbose  # also list every file and rule that fired
    py -3 tools/mc264/codemod.py PATH...    # only these files or folders

What it does (each rule is a function below; shims live in com.mentalfrostbyte.compat):
  moves          classes that moved package (RenderPipeline, RenderPipelines, VertexFormat, ShaderSource, ...)
  mth_clamp      Mth.clamp(...)                       -> MthCompat.clamp(...)      (26.3 semantics)
  sound_ui       SimpleSoundInstance.forUI(...)       -> SoundCompat.ui(...)
  dye_diffuse    x.getTextureDiffuseColor()           -> DyeCompat.textureDiffuse(x)
  mouse_pos      ...mouseHandler.xpos()/ypos()        -> MouseCompat.xpos/ypos(...mouseHandler)
  key_event      new KeyEvent(key, scan, mods)        -> new KeyEvent(key, scan, mods, false)
  extract_decl   @Override ... extractRenderState(GuiGraphicsExtractor g, int mx, int my, float pt) {
                   -> extractRenderState(GuiGraphicsExtractor g) { int mx = g.mouseX(); ... }
                 (also extractBackground, extractWidgetRenderState, extractContents, extractContent, extractLabels,
                 extractSlots, extractWindow)
  extract_super  super.extractRenderState(g, mx, my, pt) -> super.extractRenderState(g)
  hud_registry   HudElementRegistry.addLast/...(...)  -> HudCompat.addLast/...(...)  ((graphics, deltaTracker) kept)
  screen_events  ScreenEvents.afterExtract/beforeExtract(...) -> ScreenCompat....  (5-argument callbacks kept)

Not covered (fix by hand, see docs/PORTING_GUIDE.md "Minecraft 26.4.1"): the render API (RenderPassLayout, TextureHandle,
GuiPipeline, screentriangle), mixin targets (run tools/mc264/mixcheck.py), fluids, explosion knockback, slot widgets.
Standard library only.
"""
from __future__ import annotations

import argparse
import os
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DEFAULT_DIRS = ["src/main/java", "src/test/java", "src/examplePlugin/java"]
COMPAT_PKG = "com.mentalfrostbyte.compat"
# The shims call the 26.4.1 API on purpose; never rewrite them.
SKIP = {
    "src/main/java/com/mentalfrostbyte/compat/MthCompat.java",
    "src/main/java/com/mentalfrostbyte/compat/SoundCompat.java",
    "src/main/java/com/mentalfrostbyte/compat/DyeCompat.java",
    "src/main/java/com/mentalfrostbyte/compat/MouseCompat.java",
    "src/main/java/com/mentalfrostbyte/compat/HudCompat.java",
    "src/main/java/com/mentalfrostbyte/compat/ScreenCompat.java",
}

# ---- helpers -------------------------------------------------------------------------------------------------------

IDENT = r"[A-Za-z_$][\w$]*"


def mask_literals(src: str) -> str:
    """Same length as src, with comments and string/char literals replaced by spaces (newlines kept)."""
    out = list(src)
    i, n = 0, len(src)
    while i < n:
        c = src[i]
        if c == "/" and i + 1 < n and src[i + 1] == "/":
            j = src.find("\n", i)
            j = n if j < 0 else j
            for k in range(i, j):
                out[k] = " "
            i = j
        elif c == "/" and i + 1 < n and src[i + 1] == "*":
            j = src.find("*/", i + 2)
            j = n if j < 0 else j + 2
            for k in range(i, j):
                if src[k] != "\n":
                    out[k] = " "
            i = j
        elif src.startswith('"""', i):
            j = src.find('"""', i + 3)
            j = n if j < 0 else j + 3
            for k in range(i, j):
                if src[k] != "\n":
                    out[k] = " "
            i = j
        elif c in "\"'":
            j = i + 1
            while j < n and src[j] != c and src[j] != "\n":
                j += 2 if src[j] == "\\" else 1
            j = min(j + 1, n)
            for k in range(i + 1, j - 1):
                out[k] = " "
            i = j
        else:
            i += 1
    return "".join(out)


def match_paren(masked: str, open_idx: int) -> int:
    """Index of the bracket closing the one at open_idx, or -1."""
    pairs = {"(": ")", "[": "]", "{": "}"}
    stack = [pairs[masked[open_idx]]]
    i = open_idx + 1
    while i < len(masked):
        c = masked[i]
        if c in pairs:
            stack.append(pairs[c])
        elif c in ")]}":
            if not stack or c != stack[-1]:
                return -1
            stack.pop()
            if not stack:
                return i
        i += 1
    return -1


def split_args(masked: str, start: int, end: int) -> list[tuple[int, int]]:
    """Top-level comma-separated spans of masked[start:end] (the inside of a call's parentheses)."""
    spans, depth, s = [], 0, start
    for i in range(start, end):
        c = masked[i]
        if c in "([{":
            depth += 1
        elif c in ")]}":
            depth -= 1
        elif c == "," and depth == 0:
            spans.append((s, i))
            s = i + 1
    if masked[start:end].strip():
        spans.append((s, end))
    return spans


def receiver_start(masked: str, dot: int) -> int:
    """Start of the primary expression that ends just before masked[dot] == '.' (identifiers, calls, indexing)."""
    i = dot
    while True:
        j = i - 1
        while j >= 0 and masked[j].isspace():
            j -= 1
        if j < 0:
            return i
        if masked[j] in ")]":
            depth = 0
            k = j
            while k >= 0:
                if masked[k] in ")]":
                    depth += 1
                elif masked[k] in "([":
                    depth -= 1
                    if depth == 0:
                        break
                k -= 1
            j = k - 1
            while j >= 0 and masked[j].isspace():
                j -= 1
            # a call: name before '('; a parenthesised expression: stop here
            if j >= 0 and (masked[j].isalnum() or masked[j] in "_$"):
                while j >= 0 and (masked[j].isalnum() or masked[j] in "_$"):
                    j -= 1
            else:
                return k
        elif masked[j].isalnum() or masked[j] in "_$":
            while j >= 0 and (masked[j].isalnum() or masked[j] in "_$"):
                j -= 1
        else:
            return i
        start = j + 1
        k = j
        while k >= 0 and masked[k].isspace():
            k -= 1
        if k >= 0 and masked[k] == ".":
            i = k
            continue
        return start


def add_import(src: str, fqn: str) -> str:
    pkg = fqn.rsplit(".", 1)[0]
    m = re.search(r"^package\s+([\w.]+)\s*;", src, re.M)
    if m and m.group(1) == pkg:
        return src
    if re.search(r"^import\s+" + re.escape(fqn) + r"\s*;", src, re.M):
        return src
    if re.search(r"^import\s+" + re.escape(pkg) + r"\.\*\s*;", src, re.M):
        return src
    nl = "\r\n" if "\r\n" in src else "\n"
    imports = list(re.finditer(r"^import\s+[^;\n]+;", src, re.M))
    line = f"import {fqn};"
    if imports:
        at = imports[-1].end()
        return src[:at] + nl + line + src[at:]
    if m:
        at = m.end()
        return src[:at] + nl + nl + line + src[at:]
    return line + nl + src


# ---- rules ---------------------------------------------------------------------------------------------------------

MOVES = {
    "com.mojang.blaze3d.systems.ScissorState": "com.mojang.renderpearl.util.ScissorState",
    "com.mojang.renderpearl.api.pipeline.RenderPipeline": "com.mojang.blaze3d.pipeline.RenderPipeline",
    "com.mojang.renderpearl.api.pipeline.ShaderSource": "com.mojang.blaze3d.pipeline.ShaderSource",
    "com.mojang.renderpearl.api.vertex.VertexFormat": "com.mojang.blaze3d.vertex.VertexFormat",
    "com.mojang.renderpearl.api.vertex.VertexFormatElement": "com.mojang.blaze3d.vertex.VertexFormatElement",
    "com.mojang.renderpearl.backend.api.SpvModule": "com.mojang.renderpearl.api.pipeline.SpvModule",
    "com.mojang.renderpearl.frontend.shaders.GlslCompiler": "com.mojang.blaze3d.pipeline.GlslCompiler",
    "com.mojang.renderpearl.frontend.shaders.PipelineBuilder": "com.mojang.blaze3d.pipeline.PipelineBuilder",
    "net.minecraft.client.renderer.RenderPipelines": "net.minecraft.client.renderer.pipeline.RenderPipelines",
    "net.minecraft.commands.synchronization.ArgumentUtils": "net.minecraft.commands.ArgumentUtils",
    "net.minecraft.commands.synchronization.SuggestionProviders": "net.minecraft.commands.suggestions.SuggestionProviders",
    "net.minecraft.util.CryptException": "net.minecraft.util.crypto.CryptException",
    "net.minecraft.world.level.NoiseColumn": "net.minecraft.world.level.levelgen.NoiseColumn",
}


def rule_moves(src: str, path: str) -> str:
    for old, new in MOVES.items():
        src = re.sub(re.escape(old) + r"(?![\w$])", new, src)
        old_s, new_s = old.replace(".", "/"), new.replace(".", "/")
        src = re.sub(re.escape(old_s) + r"(?=[;$\"])", new_s, src)
    return src


def rule_mth_clamp(src: str, path: str) -> str:
    src2 = re.sub(r"\bnet\.minecraft\.util\.Mth\.clamp\(", f"{COMPAT_PKG}.MthCompat.clamp(", src)
    src3 = re.sub(r"(?<![\w$.])Mth\.clamp\(", "MthCompat.clamp(", src2)
    if src3 != src2:
        src3 = add_import(src3, f"{COMPAT_PKG}.MthCompat")
    return src3


def rule_sound_ui(src: str, path: str) -> str:
    src2 = re.sub(r"\bnet\.minecraft\.client\.resources\.sounds\.SimpleSoundInstance\.forUI\(", f"{COMPAT_PKG}.SoundCompat.ui(", src)
    src3 = re.sub(r"(?<![\w$.])SimpleSoundInstance\.forUI\(", "SoundCompat.ui(", src2)
    if src3 != src2:
        src3 = add_import(src3, f"{COMPAT_PKG}.SoundCompat")
    return src3


def rule_dye_diffuse(src: str, path: str) -> str:
    changed = False
    while True:
        masked = mask_literals(src)
        m = re.search(r"\.\s*getTextureDiffuseColor\s*\(\s*\)", masked)
        if not m:
            break
        start = receiver_start(masked, m.start())
        recv = src[start:m.start()].strip()
        if not recv:
            break
        src = src[:start] + f"DyeCompat.textureDiffuse({recv})" + src[m.end():]
        changed = True
    if changed:
        src = add_import(src, f"{COMPAT_PKG}.DyeCompat")
    return src


def rule_mouse_pos(src: str, path: str) -> str:
    src2 = re.sub(r"\b((?:" + IDENT + r"\s*\.\s*)*mouseHandler)\s*\.\s*(x|y)pos\s*\(\s*\)", r"MouseCompat.\2pos(\1)", src)
    if src2 != src:
        src2 = add_import(src2, f"{COMPAT_PKG}.MouseCompat")
    return src2


def rule_key_event(src: str, path: str) -> str:
    out, pos = [], 0
    masked = mask_literals(src)
    for m in re.finditer(r"\bnew\s+(?:net\.minecraft\.client\.input\.)?KeyEvent\s*\(", masked):
        open_idx = m.end() - 1
        close = match_paren(masked, open_idx)
        if close < 0:
            continue
        if len(split_args(masked, open_idx + 1, close)) == 3:
            out.append(src[pos:close])
            out.append(", false")
            pos = close
    out.append(src[pos:])
    return "".join(out)


# name -> 26.3 parameter types after the GuiGraphicsExtractor, and which of them 26.4.1 keeps
EXTRACT_SIGS = {
    "extractRenderState": (("int", "int", "float"), ()),
    "extractBackground": (("int", "int", "float"), ()),
    "extractWidgetRenderState": (("int", "int", "float"), ()),
    "extractContents": (("int", "int", "float"), ()),
    "extractContent": (("int", "int", "boolean", "float"), ("boolean",)),
    "extractLabels": (("int", "int"), ()),
    "extractSlots": (("int", "int"), ()),
    "extractWindow": (("int", "int"), ()),
}
LOCAL_FOR = {0: "mouseX()", 1: "mouseY()"}


def rule_extract_decl(src: str, path: str) -> str:
    masked = mask_literals(src)
    names = "|".join(EXTRACT_SIGS)
    decl = re.compile(r"@Override\s+(?:(?:public|protected|private|final|synchronized)\s+|@[\w.]+(?:\([^)]*\))?\s+)*"
                      r"void\s+(" + names + r")\s*\(")
    out, pos = [], 0
    for m in decl.finditer(masked):
        if m.start() < pos:
            continue
        name = m.group(1)
        open_idx = m.end() - 1
        close = match_paren(masked, open_idx)
        if close < 0:
            continue
        params = [src[a:b].strip() for a, b in split_args(masked, open_idx + 1, close)]
        old_types, keep = EXTRACT_SIGS[name]
        if len(params) != 1 + len(old_types):
            continue
        g = re.fullmatch(r"(?:final\s+)?(?:@\w+\s+)*(?:net\.minecraft\.client\.gui\.)?GuiGraphicsExtractor\s+(" + IDENT + ")", params[0])
        if not g:
            continue
        rest = []
        ok = True
        for p, t in zip(params[1:], old_types):
            pm = re.fullmatch(r"(?:final\s+)?(?:@\w+\s+)*" + t + r"\s+(" + IDENT + ")", p)
            if not pm:
                ok = False
                break
            rest.append((t, pm.group(1), p))
        if not ok:
            continue
        brace = close + 1
        while brace < len(masked) and masked[brace] in " \t\r\n":
            brace += 1
        if brace >= len(masked) or masked[brace] != "{":
            continue  # abstract or interface method; leave it to the compiler
        gname = g.group(1)
        new_params = [params[0]] + [p for (t, _, p) in rest if t in keep]
        locals_ = []
        idx_int = 0
        for t, nm, _ in rest:
            if t in keep:
                continue
            if t == "int":
                locals_.append(f"int {nm} = {gname}.{LOCAL_FOR[idx_int]};")
                idx_int += 1
            elif t == "float":
                locals_.append(f"float {nm} = {gname}.partialTicks();")
        nl = "\r\n" if "\r\n" in src else "\n"
        line_start = src.rfind("\n", 0, m.start()) + 1
        indent = re.match(r"[ \t]*", src[line_start:]).group(0)
        inner = indent + ("\t" if indent.startswith("\t") else "    ")
        out.append(src[pos:open_idx + 1])
        out.append(", ".join(new_params))
        out.append(src[close:brace + 1])
        if locals_:
            out.append(nl + inner + " ".join(locals_))
        pos = brace + 1
    out.append(src[pos:])
    return "".join(out)


def rule_extract_super(src: str, path: str) -> str:
    masked = mask_literals(src)
    out, pos = [], 0
    names = "|".join(EXTRACT_SIGS)
    for m in re.finditer(r"\bsuper\s*\.\s*(" + names + r")\s*\(", masked):
        name = m.group(1)
        open_idx = m.end() - 1
        close = match_paren(masked, open_idx)
        if close < 0:
            continue
        spans = split_args(masked, open_idx + 1, close)
        old_types, keep = EXTRACT_SIGS[name]
        if len(spans) != 1 + len(old_types):
            continue
        kept = [src[spans[0][0]:spans[0][1]].strip()]
        for (a, b), t in zip(spans[1:], old_types):
            if t in keep:
                kept.append(src[a:b].strip())
        out.append(src[pos:open_idx + 1])
        out.append(", ".join(kept))
        pos = close
    out.append(src[pos:])
    return "".join(out)


def rule_hud_registry(src: str, path: str) -> str:
    src2 = re.sub(r"(?<![\w$.])HudElementRegistry\s*\.\s*(addFirst|addLast|attachElementBefore|attachElementAfter|removeElement|replaceElement)\s*\(",
                  r"HudCompat.\1(", src)
    src2 = re.sub(r"\bnet\.fabricmc\.fabric\.api\.client\.rendering\.v1\.hud\.HudElementRegistry\s*\.\s*(addFirst|addLast|attachElementBefore|attachElementAfter|removeElement|replaceElement)\s*\(",
                  COMPAT_PKG + r".HudCompat.\1(", src2)
    if src2 != src:
        src2 = add_import(src2, f"{COMPAT_PKG}.HudCompat")
    return src2


def rule_screen_events(src: str, path: str) -> str:
    src2 = re.sub(r"(?<![\w$.])ScreenEvents\s*\.\s*(afterExtract|beforeExtract)\s*\(", r"ScreenCompat.\1(", src)
    if src2 != src:
        src2 = add_import(src2, f"{COMPAT_PKG}.ScreenCompat")
    return src2


RULES = [
    ("moves", rule_moves),
    ("mth_clamp", rule_mth_clamp),
    ("sound_ui", rule_sound_ui),
    ("dye_diffuse", rule_dye_diffuse),
    ("mouse_pos", rule_mouse_pos),
    ("key_event", rule_key_event),
    ("extract_decl", rule_extract_decl),
    ("extract_super", rule_extract_super),
    ("hud_registry", rule_hud_registry),
    ("screen_events", rule_screen_events),
]


def port_text(src: str, path: str) -> tuple[str, list[str]]:
    fired = []
    for name, fn in RULES:
        new = fn(src, path)
        if new != src:
            fired.append(name)
            src = new
    return src, fired


def iter_files(paths: list[str]):
    for p in paths:
        p = Path(p)
        if not p.is_absolute():
            p = ROOT / p
        if p.is_file() and p.suffix == ".java":
            yield p
        elif p.is_dir():
            for dp, dn, fn in os.walk(p):
                dn[:] = [d for d in dn if d not in ("build", ".gradle")]
                for f in fn:
                    if f.endswith(".java"):
                        yield Path(dp) / f


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    ap.add_argument("paths", nargs="*", help="files or folders (default: " + ", ".join(DEFAULT_DIRS) + ")")
    ap.add_argument("--check", action="store_true", help="change nothing; exit 1 if a file would change")
    ap.add_argument("--verbose", "-v", action="store_true")
    args = ap.parse_args()
    paths = args.paths or [d for d in DEFAULT_DIRS if (ROOT / d).exists()]
    counts: dict[str, int] = {}
    changed = 0
    for f in iter_files(paths):
        rel = f.resolve().relative_to(ROOT).as_posix() if f.resolve().is_relative_to(ROOT) else f.as_posix()
        if rel in SKIP:
            continue
        raw = f.read_bytes()
        try:
            src = raw.decode("utf-8")
        except UnicodeDecodeError:
            print(f"skip (not UTF-8): {rel}", file=sys.stderr)
            continue
        new, fired = port_text(src, rel)
        if new == src:
            continue
        # idempotence guard: a second pass must not change it again
        again, fired2 = port_text(new, rel)
        if again != new:
            print(f"warning: not idempotent on {rel}: {fired2}", file=sys.stderr)
        changed += 1
        for r in fired:
            counts[r] = counts.get(r, 0) + 1
        if args.verbose or args.check:
            print(f"{'would change' if args.check else 'changed'}: {rel}  [{', '.join(fired)}]")
        if not args.check:
            f.write_bytes(new.encode("utf-8"))
    summary = ", ".join(f"{k} {v}" for k, v in sorted(counts.items())) or "nothing to do"
    print(f"{'would change' if args.check else 'changed'} {changed} file(s): {summary}")
    return 1 if (args.check and changed) else 0


if __name__ == "__main__":
    sys.exit(main())
