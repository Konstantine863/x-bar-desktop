param([int]$X = 0, [int]$Y = 0)
# Клик по координатам ОКНА (не экрана): считаем от GetWindowRect, DPI-aware.
Add-Type -TypeDefinition @"
using System;
using System.Runtime.InteropServices;
public class Win32 {
  [StructLayout(LayoutKind.Sequential)] public struct RECT { public int Left, Top, Right, Bottom; }
  [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
  [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out RECT r);
  [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
  [DllImport("user32.dll")] public static extern bool SetCursorPos(int x, int y);
  [DllImport("user32.dll")] public static extern void mouse_event(uint f, uint dx, uint dy, uint d, UIntPtr e);
}
"@
[Win32]::SetProcessDPIAware() | Out-Null
$p = Get-Process | Where-Object { $_.MainWindowTitle -like '*X-BAR*' } | Select-Object -First 1
if (-not $p) { 'NO_WINDOW'; exit 1 }
$r = New-Object Win32+RECT
[Win32]::GetWindowRect($p.MainWindowHandle, [ref]$r) | Out-Null
$ax = $r.Left + $X
$ay = $r.Top + $Y
[Win32]::SetForegroundWindow($p.MainWindowHandle) | Out-Null
Start-Sleep -Milliseconds 350
[Win32]::SetCursorPos($ax, $ay)
Start-Sleep -Milliseconds 150
[Win32]::mouse_event(0x0002, 0, 0, 0, [UIntPtr]::Zero)
Start-Sleep -Milliseconds 90
[Win32]::mouse_event(0x0004, 0, 0, 0, [UIntPtr]::Zero)
"rect=$($r.Left),$($r.Top) click=$ax,$ay"
