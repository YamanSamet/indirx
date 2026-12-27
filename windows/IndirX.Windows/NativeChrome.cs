using System.Runtime.InteropServices;
using System.Runtime.CompilerServices;
using System.Windows;
using System.Windows.Interop;
using System.Windows.Media.Imaging;

namespace IndirX.Windows;

internal static class NativeChrome
{
    private const int DarkMode = 20, OldDarkMode = 19, CornerPreference = 33, CaptionColor = 35, TextColor = 36, BorderColor = 34;
    private const int Caption = 0x0020150F, Text = 0x00FFF2ED;
    private sealed class ThemeState { public int CaptionResult = int.MinValue; }
    private static readonly ConditionalWeakTable<Window, ThemeState> Themes = new();

    [DllImport("dwmapi.dll")]
    private static extern int DwmSetWindowAttribute(nint window, int attribute, ref int value, int size);
    [DllImport("dwmapi.dll")]
    private static extern int DwmGetWindowAttribute(nint window, int attribute, out int value, int size);

    public static void Apply(Window window)
    {
        var handle = new WindowInteropHelper(window).Handle;
        var enabled = 1;
        if (DwmSetWindowAttribute(handle, DarkMode, ref enabled, sizeof(int)) != 0)
            DwmSetWindowAttribute(handle, OldDarkMode, ref enabled, sizeof(int));
        // Explicit caption/border colors are supported on Windows 11; Windows 10
        // keeps its native dark caption with the immersive-dark-mode setting above.
        var caption = Caption; var text = Text;
        Themes.GetValue(window, _ => new ThemeState()).CaptionResult = DwmSetWindowAttribute(handle, CaptionColor, ref caption, sizeof(int));
        DwmSetWindowAttribute(handle, TextColor, ref text, sizeof(int));
        if (OperatingSystem.IsWindowsVersionAtLeast(10, 0, 22000))
        {
            // WindowChrome already clips to the raised frame. A second DWM border
            // would draw a smaller-radius outline behind it on Windows 11.
            var noBorder = unchecked((int)0xFFFFFFFE); // DWMWA_COLOR_NONE
            var customCorners = 1; // DWMWCP_DONOTROUND
            DwmSetWindowAttribute(handle, BorderColor, ref noBorder, sizeof(int));
            DwmSetWindowAttribute(handle, CornerPreference, ref customCorners, sizeof(int));
        }
    }

    public static bool IsDark(Window window)
    {
        var handle = new WindowInteropHelper(window).Handle;
        return (DwmGetWindowAttribute(handle, DarkMode, out var value, sizeof(int)) == 0 && value == 1) ||
            (DwmGetWindowAttribute(handle, OldDarkMode, out value, sizeof(int)) == 0 && value == 1);
    }

    // DWMWA_CAPTION_COLOR is documented for DwmSetWindowAttribute; some Windows
    // builds reject a matching DwmGetWindowAttribute request. Check the setter's
    // HRESULT, not an unsupported getter, to verify the requested color was applied.
    public static bool HasMatchingCaption(Window window) =>
        Themes.TryGetValue(window, out var state) &&
        (state.CaptionResult == 0 ||
            // Optional custom colors are unsupported on Windows 10 and some
            // server/desktop builds. Keep the verified native dark caption there.
            (state.CaptionResult == unchecked((int)0x80070057) && IsDark(window)));

    public static object Diagnostics(Window window)
    {
        var query = DwmGetWindowAttribute(new WindowInteropHelper(window).Handle, CaptionColor, out var value, sizeof(int));
        return new
        {
            CaptionSetResult = Themes.TryGetValue(window, out var state) ? state.CaptionResult : int.MinValue,
            CaptionQueryResult = query, CaptionValue = $"0x{(uint)value:X8}", WindowsBuild = Environment.OSVersion.Version.Build
        };
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct Rect { public int Left, Top, Right, Bottom; }
    [StructLayout(LayoutKind.Sequential)]
    private struct MonitorInfo { public int Size; public Rect Monitor, Work; public int Flags; }
    [DllImport("user32.dll")] private static extern nint MonitorFromWindow(nint window, int flags);
    [DllImport("user32.dll")] private static extern bool GetMonitorInfoW(nint monitor, ref MonitorInfo info);
    [DllImport("user32.dll")] private static extern bool GetWindowRect(nint window, out Rect rectangle);
    [DllImport("user32.dll")] private static extern int GetWindowRgn(nint window, nint region);
    [DllImport("gdi32.dll")] private static extern nint CreateRectRgn(int left, int top, int right, int bottom);
    [DllImport("gdi32.dll")] private static extern bool PtInRegion(nint region, int x, int y);
    [DllImport("user32.dll")] private static extern nint GetWindowDC(nint window);
    [DllImport("user32.dll")] private static extern int ReleaseDC(nint window, nint dc);
    [DllImport("user32.dll")] private static extern bool PrintWindow(nint window, nint dc, uint flags);
    [DllImport("gdi32.dll")] private static extern nint CreateCompatibleDC(nint dc);
    [DllImport("gdi32.dll")] private static extern nint CreateCompatibleBitmap(nint dc, int width, int height);
    [DllImport("gdi32.dll")] private static extern nint SelectObject(nint dc, nint value);
    [DllImport("gdi32.dll")] private static extern bool DeleteObject(nint value);
    [DllImport("gdi32.dll")] private static extern bool DeleteDC(nint dc);

    // A WPF screenshot alone cannot detect an opaque HWND behind the painted corners.
    public static bool MatchesRoundedFrame(Window window)
    {
        var handle = new WindowInteropHelper(window).Handle;
        if (!GetWindowRect(handle, out var rect)) return false;
        var region = CreateRectRgn(0, 0, 0, 0);
        if (region == 0) return false;
        try
        {
            if (GetWindowRgn(handle, region) != 3) return false; // COMPLEXREGION
            var dpi = System.Windows.Media.VisualTreeHelper.GetDpi(window);
            bool CornersAt(int inset, bool inside)
            {
                int x = (int)Math.Round(inset * dpi.DpiScaleX), y = (int)Math.Round(inset * dpi.DpiScaleY);
                int right = rect.Right - rect.Left - 1 - x, bottom = rect.Bottom - rect.Top - 1 - y;
                return PtInRegion(region, x, y) == inside && PtInRegion(region, right, y) == inside &&
                    PtInRegion(region, x, bottom) == inside && PtInRegion(region, right, bottom) == inside;
            }
            // The diagonal of an 18-DIP corner crosses the rim at about 5.3 DIPs.
            return CornersAt(4, false) && CornersAt(8, true);
        }
        finally { DeleteObject(region); }
    }

    // Windows reports work areas in physical pixels, WPF lays out the window in DIPs.
    public static (double Top, double Bottom) WorkArea(Window window)
    {
        var handle = new WindowInteropHelper(window).Handle;
        var info = new MonitorInfo { Size = Marshal.SizeOf<MonitorInfo>() };
        if (handle == 0 || !GetMonitorInfoW(MonitorFromWindow(handle, 2), ref info))
            return (SystemParameters.WorkArea.Top, SystemParameters.WorkArea.Bottom);
        var scale = System.Windows.Media.VisualTreeHelper.GetDpi(window).DpiScaleY;
        return (Math.Ceiling(info.Work.Top / scale), Math.Floor(info.Work.Bottom / scale));
    }

    // Capture only our window, including its native title bar, for smoke-test review.
    public static void SaveWindowImage(Window window, string file)
    {
        var handle = new WindowInteropHelper(window).Handle;
        if (!GetWindowRect(handle, out var rect)) return;
        var source = GetWindowDC(handle);
        var memory = CreateCompatibleDC(source);
        var bitmap = CreateCompatibleBitmap(source, rect.Right - rect.Left, rect.Bottom - rect.Top);
        var previous = SelectObject(memory, bitmap);
        try
        {
            if (!PrintWindow(handle, memory, 2)) return;
            var image = Imaging.CreateBitmapSourceFromHBitmap(bitmap, nint.Zero, Int32Rect.Empty, BitmapSizeOptions.FromEmptyOptions());
            var encoder = new PngBitmapEncoder();
            encoder.Frames.Add(BitmapFrame.Create(image));
            using var stream = System.IO.File.Create(file);
            encoder.Save(stream);
        }
        finally
        {
            SelectObject(memory, previous); DeleteObject(bitmap); DeleteDC(memory); ReleaseDC(handle, source);
        }
    }
}
