param([string]$Marker = (Split-Path -Leaf (Resolve-Path "$PSScriptRoot\..\..")), [int]$Seconds = 240, [string]$Log,
      [ValidateSet('Shift', 'Ctrl')][string]$Key = 'Shift')
# Marker: text in the game's java command line that picks this checkout's client (default: the checkout's folder name).
# Key: Shift (plugin safe mode) or Ctrl (choose the mode again instead of the remembered one).
# Holds the key for this worktree's own game window only: no system-wide input (no SendInput, no async key state).
# It attaches to the window's thread input, marks the key down in that shared per-thread key state (what GLFW's
# GetKeyState check reads) and posts key-down messages to the window, until the client log says the key was seen
# or the time runs out. Then it clears the key, posts key-up and detaches.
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
  public static void Hold(int vk, int left, bool down) {
    byte[] s = new byte[256];
    GetKeyboardState(s);
    byte v = down ? (byte)0x80 : (byte)0;
    s[vk] = v; s[left] = v;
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
# virtual key, its left-hand key, scan code
$vk, $left, $scan = if ($Key -eq 'Ctrl') { 0x11, 0xA2, 0x1D } else { 0x10, 0xA0, 0x2A }
$down = [IntPtr](1 -bor ($scan -shl 16))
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
      if ($attached) { [W]::Hold($vk, $left, $true) }
      [void][W]::PostMessage($hwnd, 0x100, [IntPtr]$vk, $down)
      $posted++
      if ($Log -and (Test-Path $Log) -and (Select-String -Path $Log -Pattern "$Key is held" -Quiet)) {
        Write-Output "seen after $posted posts"
        break
      }
    }
    Start-Sleep -Milliseconds 25
  }
} finally {
  if ($attached) {
    [W]::Hold($vk, $left, $false)
    [void][W]::AttachThreadInput($me, $game, $false)
  }
  if ($hwnd -ne [IntPtr]::Zero) {
    [void][W]::PostMessage($hwnd, 0x101, [IntPtr]$vk, [IntPtr](1 -bor ($scan -shl 16) -bor (1 -shl 30) -bor (1 -shl 31)))
  }
  Write-Output "posted $posted"
}
