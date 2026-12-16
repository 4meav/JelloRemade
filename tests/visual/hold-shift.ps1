param([string]$Marker = (Split-Path -Leaf (Resolve-Path "$PSScriptRoot\..\..")), [int]$Seconds = 240, [string]$Log)
# Marker: text in the game's java command line that picks this checkout's client (default: the checkout's folder name).
# Holds Shift for this worktree's own game window only: no system-wide input (no SendInput, no async key state).
# It attaches to the window's thread input, marks Shift down in that shared per-thread key state (what GLFW's
# GetKeyState check reads) and posts Shift key-down messages to the window, until the client log says Shift was seen
# or the time runs out. Then it clears Shift, posts key-up and detaches.
Add-Type @"
using System;
using System.Runtime.InteropServices;
public static class W {
  [DllImport("user32.dll")] public static extern bool PostMessage(IntPtr h, uint m, IntPtr w, IntPtr l);
  [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
  [DllImport("user32.dll")] public static extern bool AttachThreadInput(uint a, uint b, bool attach);
  [DllImport("user32.dll")] public static extern bool GetKeyboardState(byte[] s);
  [DllImport("user32.dll")] public static extern bool SetKeyboardState(byte[] s);
  [DllImport("kernel32.dll")] public static extern uint GetCurrentThreadId();
  public static void Shift(bool down) {
    byte[] s = new byte[256];
    GetKeyboardState(s);
    byte v = down ? (byte)0x80 : (byte)0;
    s[0x10] = v; s[0xA0] = v;
    SetKeyboardState(s);
  }
}
"@
$deadline = (Get-Date).AddSeconds($Seconds)
$hwnd = [IntPtr]::Zero
$me = [W]::GetCurrentThreadId()
$game = 0
$attached = $false
$posted = 0
$down = [IntPtr](1 -bor (0x2A -shl 16))
try {
  while ((Get-Date) -lt $deadline) {
    if ($hwnd -eq [IntPtr]::Zero) {
      $procs = Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='javaw.exe'" | Where-Object { $_.CommandLine -like "*$Marker*" }
      foreach ($p in $procs) {
        $gp = Get-Process -Id $p.ProcessId -ErrorAction SilentlyContinue
        if ($gp -and $gp.MainWindowHandle -ne [IntPtr]::Zero) {
          $hwnd = $gp.MainWindowHandle
          $pidOut = [uint32]0
          $game = [W]::GetWindowThreadProcessId($hwnd, [ref]$pidOut)
          $attached = [W]::AttachThreadInput($me, $game, $true)
          Write-Output "window $($p.ProcessId) $hwnd thread $game attached $attached"
          break
        }
      }
    }
    if ($hwnd -ne [IntPtr]::Zero) {
      if ($attached) { [W]::Shift($true) }
      [void][W]::PostMessage($hwnd, 0x100, [IntPtr]0x10, $down)
      $posted++
      if ($Log -and (Test-Path $Log) -and (Select-String -Path $Log -Pattern 'Shift is held' -Quiet)) {
        Write-Output "seen after $posted posts"
        break
      }
    }
    Start-Sleep -Milliseconds 25
  }
} finally {
  if ($attached) {
    [W]::Shift($false)
    [void][W]::AttachThreadInput($me, $game, $false)
  }
  if ($hwnd -ne [IntPtr]::Zero) {
    [void][W]::PostMessage($hwnd, 0x101, [IntPtr]0x10, [IntPtr](1 -bor (0x2A -shl 16) -bor (1 -shl 30) -bor (1 -shl 31)))
  }
  Write-Output "posted $posted"
}
