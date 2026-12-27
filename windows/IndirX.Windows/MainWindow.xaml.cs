using System.Collections.ObjectModel;
using System.ComponentModel;
using System.Globalization;
using System.IO;
using System.Reflection;
using System.Text.Json;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Shell;
using IndirX.Core;
using Microsoft.Win32;

namespace IndirX.Windows;

public sealed class SelectableItem(MediaItem item, bool playlist) : INotifyPropertyChanged
{
    public MediaItem Item { get; } = item;
    public Visibility SelectionVisibility => playlist ? Visibility.Visible : Visibility.Collapsed;
    private bool selected = !playlist;
    public bool Selected { get => selected; set { selected = value; PropertyChanged?.Invoke(this, new(nameof(Selected))); } }
    public event PropertyChangedEventHandler? PropertyChanged;
}

public partial class MainWindow : Window
{
    private readonly string data = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "IndirX");
    private readonly string tools = Path.Combine(AppContext.BaseDirectory, "tools");
    private readonly ObservableCollection<SelectableItem> items = [];
    private readonly List<string> history = [];
    private readonly SettingsStore store;
    private UserSettings settings;
    private CancellationTokenSource? cancellation;
    private Task? operation;
    private bool initialized, playlist, closing;
    private string? resolvedLink;
    private long linkRevision;
    private string resultsLayoutDetail = "";

    public MainWindow()
    {
        store = new SettingsStore(Path.Combine(data, "settings.json"));
        settings = store.Load();
        InitializeComponent();
        ResultsList.ItemsSource = items;
        VersionText.Text = $"İNDİRX {Assembly.GetExecutingAssembly().GetName().Version?.ToString(3)}";
        AudioMode.IsChecked = settings.AudioMode;
        VideoMode.IsChecked = !settings.AudioMode;
        RefreshFormat();
        FolderPath.Text = settings.Folder;
        initialized = true;
        UpdateSelection();
        LocationChanged += (_, _) => UpdateHeightLimit();
        DpiChanged += (_, _) => UpdateHeightLimit();
        SizeChanged += (_, change) =>
        {
            if (!change.HeightChanged || WindowState != WindowState.Normal || !IsLoaded) return;
            // Growing downwards near the taskbar must not push the download button off screen.
            var area = NativeChrome.WorkArea(this);
            if (Top + ActualHeight > area.Bottom) Top = Math.Max(area.Top, area.Bottom - ActualHeight);
        };
    }

    protected override void OnSourceInitialized(EventArgs e)
    {
        base.OnSourceInitialized(e);
        NativeChrome.Apply(this);
        UpdateHeightLimit();
    }

    private void UpdateHeightLimit()
    {
        if (WindowState != WindowState.Normal) return;
        var area = NativeChrome.WorkArea(this);
        var limit = Math.Min(660, area.Bottom - area.Top);
        if (MaxHeight == limit) return;
        MaxHeight = limit;
        FitContent();
    }

    protected override void OnContentRendered(EventArgs e)
    {
        base.OnContentRendered(e);
        NativeChrome.Apply(this);
    }

    private Point Position(FrameworkElement element) => element.TransformToAncestor(MainLayout).Transform(new Point());

    private bool LayoutMatchesRequest()
    {
        var link = Position(LinkCard);
        var preferences = Position(PreferencesCard);
        var downloads = Position(DownloadsCard);
        var footer = Position(FooterPanel);
        var format = Position(FormatBox);
        var folder = Position(FolderText);
        var chooseFolder = Position(ChooseFolderButton);
        var logo = Position(BrandLogo);
        var title = Position(BrandTitle);
        var origin = MainLayout.TranslatePoint(new Point(), this);
        var center = MainLayout.ActualWidth / 2;
        var brandFits = CompactBrand
            ? BrandLogo.ActualWidth >= 36 && logo.X + BrandLogo.ActualWidth < title.X &&
                Math.Abs((logo.X + title.X + BrandTitle.ActualWidth) / 2 - center) < 2
            : BrandLogo.ActualWidth >= 64 && Math.Abs(logo.X + BrandLogo.ActualWidth / 2 - center) < 2 &&
                Math.Abs(title.X + BrandTitle.ActualWidth / 2 - center) < 2 && title.Y >= logo.Y + BrandLogo.ActualHeight;
        var cardsFit = DownloadsCard.IsVisible
            ? downloads.Y + 1 >= link.Y + LinkCard.ActualHeight && Math.Abs(downloads.X - link.X) < 2 &&
                Math.Abs(DownloadsCard.ActualWidth - LinkCard.ActualWidth) < 2 &&
                preferences.Y + 1 >= downloads.Y + DownloadsCard.ActualHeight
            : items.Count == 0 && preferences.Y + 1 >= link.Y + LinkCard.ActualHeight &&
                preferences.Y - link.Y - LinkCard.ActualHeight < 15;
        return WindowChrome.GetWindowChrome(this) is { } chrome && NativeChrome.MatchesRoundedFrame(this) &&
            ActualHeight <= MaxHeight + 1 && brandFits && cardsFit && LinkBox.IsVisible && FormatBox.IsVisible &&
            origin.X > 0 && origin.Y > 0 && origin.Y + MainLayout.ActualHeight < ActualHeight &&
            chrome.CaptionHeight >= origin.Y + title.Y + BrandTitle.ActualHeight &&
            chrome.CaptionHeight <= origin.Y + link.Y + 1 &&
            WindowChrome.GetIsHitTestVisibleInChrome(CloseWindowButton) &&
            WindowChrome.GetIsHitTestVisibleInChrome(MinimizeWindowButton) &&
            FormatBox.SelectedItem is MediaFormat selectedFormat &&
            FormatBox.Template.FindName("SelectedFormat", FormatBox) is TextBlock displayed &&
            displayed.Text == selectedFormat.Name && displayed.ActualHeight <= FormatBox.ActualHeight &&
            Math.Abs(format.X - chooseFolder.X) < 2 &&
            Math.Abs(FormatBox.ActualWidth - ChooseFolderButton.ActualWidth) < 2 &&
            format.X >= Position(AudioMode).X + AudioMode.ActualWidth &&
            folder.Y + 1 >= format.Y + FormatBox.ActualHeight &&
            chooseFolder.X >= folder.X + FolderText.ActualWidth &&
            chooseFolder.Y + ChooseFolderButton.ActualHeight <= preferences.Y + PreferencesCard.ActualHeight &&
            Math.Abs(link.X - preferences.X) < 2 &&
            Math.Abs(LinkCard.ActualWidth - PreferencesCard.ActualWidth) < 2 &&
            footer.Y + 1 >= preferences.Y + PreferencesCard.ActualHeight &&
            footer.Y + FooterPanel.ActualHeight <= MainLayout.ActualHeight + 1 &&
            DownloadButton.IsVisible &&
            VersionText.Text == $"İNDİRX {Assembly.GetExecutingAssembly().GetName().Version?.ToString(3)}";
    }

    private bool ResultsStayInFlow(string? previewFile)
    {
        // Exercise the real renderer and routed wheel event, without network or
        // settings writes. Short lists fit their rows; long ones scroll in place.
        if (items.Count != 0 || history.Count != 0 || cancellation != null) return false;
        try
        {
            var previousHeight = ActualHeight;
            foreach (var (collection, count) in new[] { (false, 1), (true, 1), (true, 2), (true, 3), (true, 4), (true, 5), (true, 6), (true, 7), (true, 500), (false, 1) })
            {
                var media = Enumerable.Range(1, count)
                    .Select(index => new MediaItem($"Örnek video {index} — yerleşim testi", "https://www.youtube.com/watch?v=BaW_jenozKc", "0:30")).ToArray();
                RenderFound(new MediaResult("Örnek liste — yerleşim testi", media, collection));
                UpdateLayout();
                if (!LayoutMatchesRequest())
                {
                    resultsLayoutDetail = $"Controls: left bottom {Position(PreferencesCard).Y + PreferencesCard.ActualHeight}, right bottom {Position(DownloadsCard).Y + DownloadsCard.ActualHeight}, footer {Position(FooterPanel).Y}, layout height {MainLayout.ActualHeight}";
                    return false;
                }
                var showSelection = collection && count > 1;
                if (!ResultsPanel.IsDescendantOf(DownloadsCard) || ResultsList.Items.Count != media.Length ||
                    !DownloadsCard.IsVisible || OperationPanel.Visibility != Visibility.Collapsed ||
                    PlaylistHeader.Visibility != (showSelection ? Visibility.Visible : Visibility.Collapsed) ||
                    (!showSelection && SelectionText.Text.Length != 0)) { resultsLayoutDetail = $"Flow: playlist={collection}"; return false; }
                if (previewFile != null && (!collection || count == 500))
                    SaveThemePreview(collection ? previewFile.Replace(".detected.png", ".playlist.png") : previewFile);
                if (count == 1 && (DownloadsCard.ActualHeight > ResultsList.ActualHeight + 68 || ActualHeight >= 610))
                    { resultsLayoutDetail = $"Too much space for one item: card={DownloadsCard.ActualHeight}, height={ActualHeight}"; return false; }
                if (count > 1 && ActualHeight + 1 < previousHeight)
                    { resultsLayoutDetail = $"Shrank at {count} items: height={ActualHeight}, previous={previousHeight}"; return false; }
                previousHeight = ActualHeight;
                if (showSelection)
                {
                    if (ResultsList.ActualHeight < 30 || ResultsList.ActualHeight > DownloadsViewport.ActualHeight + 2) { resultsLayoutDetail = $"List viewport"; return false; }
                    var button = Position(SelectAllButton);
                    var icon = Position(PlaylistIcon);
                    var title = Position(CollectionTitle);
                    if (Math.Abs(icon.X - button.X) > 1 || icon.Y + PlaylistIcon.ActualHeight >= button.Y ||
                        title.X <= icon.X + PlaylistIcon.ActualWidth || title.Y + CollectionTitle.ActualHeight >= button.Y ||
                        button.Y + SelectAllButton.ActualHeight >= Position(ResultsList).Y)
                        { resultsLayoutDetail = $"Playlist order: icon={icon}, title={title}, button={button}"; return false; }
                    var counter = Position(SelectionText);
                    var gap = counter.X - button.X - SelectAllButton.ActualWidth;
                    if (Math.Abs(button.X - Position(ResultsList).X) > 1 || gap is <= 0 or > 16 ||
                        counter.Y >= button.Y + SelectAllButton.ActualHeight || counter.Y + SelectionText.ActualHeight <= button.Y ||
                        SelectionText.Text != $"{count} içerik • 0 seçili")
                        { resultsLayoutDetail = $"Playlist header: button={button}, counter={counter}, gap={gap}"; return false; }
                    if (items.Any(item => item.Selected)) return false;
                    SelectAll_Click(this, new RoutedEventArgs());
                    UpdateLayout();
                    if (!items.All(item => item.Selected) || SelectionText.Text != $"{count} içerik • {count} seçili" ||
                        Position(SelectAllButton).X != button.X || Position(SelectionText).X != counter.X)
                        { resultsLayoutDetail = "Playlist selection count or position changed unexpectedly"; return false; }
                    SelectAll_Click(this, new RoutedEventArgs());
                    if (items.Any(item => item.Selected)) return false;
                    if (count == 500 && !PlaylistScrollMatches()) return false;
                }
                else
                {
                    if (ResultsList.Template.FindName("PART_ScrollViewer", ResultsList) is not ScrollViewer { ComputedVerticalScrollBarVisibility: Visibility.Collapsed } ||
                        !items.Single().Selected || ResultsList.ItemContainerGenerator.ContainerFromIndex(0) is not ListBoxItem row ||
                        Math.Abs(ResultsList.ActualHeight - row.ActualHeight) > 2) { resultsLayoutDetail = $"Single: list={ResultsList.ActualHeight}, row={(ResultsList.ItemContainerGenerator.ContainerFromIndex(0) as ListBoxItem)?.ActualHeight}, card={DownloadsCard.ActualHeight}"; return false; }
                }
            }
            resultsLayoutDetail = "PASS: automatic sizing for 1-7 items, wheel and right scrollbar at 500, return to one item";
            return true;
        }
        finally { ResetFound(); ClearStatus(); UpdateLayout(); }
    }

    private bool PlaylistScrollMatches(string? preview = null)
    {
        if (ResultsList.Template.FindName("PART_ScrollViewer", ResultsList) is not ScrollViewer scroller)
        {
            resultsLayoutDetail = "Missing scroll viewer";
            return false;
        }
        var footerPosition = Position(FooterPanel);
        var preferencesPosition = Position(PreferencesCard);
        var headingPosition = Position(PlaylistIcon);
        var buttonPosition = Position(SelectAllButton);
        var listHeight = ResultsList.ActualHeight;
        bool FixedLayout() => Position(FooterPanel) == footerPosition &&
            Position(PlaylistIcon) == headingPosition && Position(SelectAllButton) == buttonPosition &&
            Position(PreferencesCard) == preferencesPosition && ResultsList.ActualHeight == listHeight;
        bool Failed(string step)
        {
            resultsLayoutDetail = $"{step}: count={items.Count}, height={ResultsList.ActualHeight}, viewport={scroller.ViewportHeight}, scrollable={scroller.ScrollableHeight}, offset={scroller.VerticalOffset}, footer={footerPosition} -> {Position(FooterPanel)}";
            return false;
        }
        if (listHeight < Math.Max(30, MaxHeight - 430) || listHeight > 238 || scroller.ScrollableHeight <= 0) return Failed("List bounds");
        scroller.ScrollToTop(); UpdateLayout();
        if (scroller.Template.FindName("PART_VerticalScrollBar", scroller) is not ScrollBar { IsVisible: true } bar ||
            bar.Template.FindName("PART_Track", bar) is not Track { Thumb: { IsVisible: true } thumb } ||
            Position(bar).X < Position(ResultsList).X + ResultsList.ActualWidth - 24 || thumb.ActualHeight < 23)
            return Failed("Right scrollbar");
        var top = Position(thumb).Y;
        var wheel = new MouseWheelEventArgs(Mouse.PrimaryDevice, Environment.TickCount, -120) { RoutedEvent = Mouse.PreviewMouseWheelEvent };
        ResultsList.RaiseEvent(wheel); UpdateLayout();
        if (!wheel.Handled || scroller.VerticalOffset <= 0 || !FixedLayout()) return Failed("Wheel down");
        thumb.RaiseEvent(new DragStartedEventArgs(0, 0) { RoutedEvent = Thumb.DragStartedEvent });
        thumb.RaiseEvent(new DragDeltaEventArgs(0, bar.ActualHeight) { RoutedEvent = Thumb.DragDeltaEvent });
        thumb.RaiseEvent(new DragCompletedEventArgs(0, bar.ActualHeight, false) { RoutedEvent = Thumb.DragCompletedEvent });
        UpdateLayout();
        if (Position(thumb).Y <= top || scroller.VerticalOffset + 1 < scroller.ScrollableHeight ||
            ResultsList.ItemContainerGenerator.ContainerFromIndex(items.Count - 1) is null || !FixedLayout())
            return Failed("Drag to last row");
        if (preview != null) SaveThemePreview(preview.Replace(".detected.png", ".last.png"));
        wheel = new MouseWheelEventArgs(Mouse.PrimaryDevice, Environment.TickCount, -120) { RoutedEvent = Mouse.PreviewMouseWheelEvent };
        ResultsList.RaiseEvent(wheel); UpdateLayout();
        if (!wheel.Handled || !FixedLayout()) return Failed("Wheel at end");
        wheel = new MouseWheelEventArgs(Mouse.PrimaryDevice, Environment.TickCount, 120) { RoutedEvent = Mouse.PreviewMouseWheelEvent };
        var bottom = scroller.VerticalOffset;
        ResultsList.RaiseEvent(wheel); UpdateLayout();
        if (!wheel.Handled || scroller.VerticalOffset >= bottom || !FixedLayout()) return Failed($"Wheel up from {bottom}");
        if (preview != null)
        {
            scroller.ScrollToVerticalOffset(bottom / 2); UpdateLayout();
            SaveThemePreview(preview.Replace(".detected.png", ".middle.png"));
        }
        scroller.ScrollToTop(); UpdateLayout();
        return true;
    }

    private static bool HasFolderOpenButton(DependencyObject parent)
    {
        if (parent is Button button && string.Equals(button.Content?.ToString(), "Kayıt klasörünü aç", StringComparison.Ordinal)) return true;
        for (var i = 0; i < VisualTreeHelper.GetChildrenCount(parent); i++)
            if (HasFolderOpenButton(VisualTreeHelper.GetChild(parent, i))) return true;
        return false;
    }

    public object Diagnostics(string? detectedPreview = null, string? downloadingPreview = null) => new
    {
        Title, ItemCount = items.Count, HistoryCount = history.Count,
        ToolsPresent = new[] { "yt-dlp.exe", "ffmpeg.exe", "ffprobe.exe", "deno.exe" }.All(file => File.Exists(Path.Combine(tools, file))),
        Background = Background.ToString(), Format = (FormatBox.SelectedItem as MediaFormat)?.Name,
        DownloadEnabled = DownloadButton.IsEnabled,
        ContentActionFlowCorrect = ContentActionFlowMatches(detectedPreview),
        WindowIconPresent = Icon != null, BrandLogoPresent = BrandLogo.Source != null,
        LayoutCorrect = WindowState == WindowState.Normal && ResizeMode == ResizeMode.CanMinimize &&
            Width == 760 && MaxHeight <= 660 && ActualHeight < 500 && CaptionPanel.Children.Count == 2 && CloseWindowButton.IsVisible && MinimizeWindowButton.IsVisible && LayoutMatchesRequest(), FolderOpenRemoved = !HasFolderOpenButton(this),
        ResultsFlowCorrect = ResultsStayInFlow(detectedPreview),
        UpdateControlsRemoved = !HasRemovedText(this),
        ResultsLayoutDetail = resultsLayoutDetail,
        ResultsInDownloads = ResultsPanel.IsDescendantOf(DownloadsCard),
        IdleStatusHidden = OperationPanel.Visibility == Visibility.Collapsed && StatusText.Text.Length == 0,
        DownloadThemeCorrect = DownloadThemeMatches(downloadingPreview),
        DownloadSurfaceLightRatio = downloadSurfaceLightRatio,
        DarkTitleBar = NativeChrome.IsDark(this), CaptionMatchesTheme = NativeChrome.HasMatchingCaption(this),
        NativeCaption = NativeChrome.Diagnostics(this),
        AndroidLogoHash = File.ReadAllText(Path.Combine(AppContext.BaseDirectory, "Assets", "Branding.sha256")).Trim(),
        Version = Assembly.GetExecutingAssembly().GetName().Version?.ToString(3)
    };

    private void MinimizeWindow_Click(object sender, RoutedEventArgs e) => SystemCommands.MinimizeWindow(this);

    private void CloseWindow_Click(object sender, RoutedEventArgs e) => Close();

    private void Paste_Click(object sender, RoutedEventArgs e)
    {
        try { LinkBox.Text = Clipboard.GetText(); }
        catch (Exception error) { ShowError(error); }
    }

    private bool HasCurrentResults => items.Count > 0 && resolvedLink == LinkBox.Text;

    private void LinkBox_TextChanged(object sender, TextChangedEventArgs e)
    {
        if (!initialized) return;
        linkRevision++;
        ResetFound();
        if (cancellation == null) ClearStatus();
    }

    private async void ContentAction_Click(object sender, RoutedEventArgs e)
    {
        if (cancellation != null) return;
        await FindAsync();
    }

    private async void Download_Click(object sender, RoutedEventArgs e) => await DownloadAsync();

    private async Task FindAsync()
    {
        if (cancellation != null) return;
        string url;
        try { url = PlatformPolicy.FromText(LinkBox.Text); }
        catch (Exception error) { ShowError(error); return; }
        LinkBox.Text = url;
        ResetFound();
        var revision = linkRevision;
        operation = BusyAsync(async token =>
        {
            EnsureTools();
            SetStatus("İçerikler aranıyor…", "Bağlantı çözümleniyor. Çalma listelerinde en fazla 500 içerik gösterilir.");
            var json = await ProcessRunner.RunAsync(Path.Combine(tools, "yt-dlp.exe"), Commands.Inspect(url, tools), tools, token);
            var found = MediaParser.Parse(json, url);
            // Never restore results for a link that was replaced while resolving.
            CompleteFind(found, revision);
        });
        await operation;
    }

    private void CompleteFind(MediaResult found, long revision)
    {
        if (revision == linkRevision) RenderFound(found);
        else ClearStatus();
    }

    private void SelectAll_Click(object sender, RoutedEventArgs e)
    {
        var select = items.Any(item => !item.Selected);
        foreach (var item in items) item.Selected = select;
        UpdateSelection();
    }

    private bool ShortScreen => MaxHeight < 540 || (items.Count > 0 && MaxHeight < 615);
    private bool CompactBrand => items.Count > 3 || ShortScreen;

    private void FitContent()
    {
        var compact = CompactBrand;
        // Reclaim header space as the list grows; short lists use only their measured height.
        BrandRow.Height = new GridLength(ShortScreen ? 56 : items.Count switch { <= 3 => 110, 4 => 78, 5 => 52, _ => 56 });
        BrandPanel.Orientation = compact ? Orientation.Horizontal : Orientation.Vertical;
        BrandTitle.Margin = compact ? new Thickness(10, 0, 0, 0) : new Thickness(0, 2, 0, 0);
        BrandLogo.Width = BrandLogo.Height = compact ? 40 : 64;
        LogoFrame.CornerRadius = new CornerRadius(compact ? 9 : 14);
        LinkHeading.Visibility = items.Count > 5 || ShortScreen ? Visibility.Collapsed : Visibility.Visible;
        // Keep room for the two-line playlist header and seven rows at full height.
        var tight = playlist && (items.Count >= 7 || ShortScreen);
        var padding = new Thickness(15, 6, 15, 6);
        LinkCard.Padding = DownloadsCard.Padding = tight ? padding : new Thickness(15, 10, 15, 10);
        PreferencesCard.Padding = tight ? padding : new Thickness(15, 13, 15, 13);
        WindowChrome.GetWindowChrome(this)!.CaptionHeight = BrandRow.Height.Value + 10;
    }

    private void ResetFound()
    {
        resolvedLink = null;
        items.Clear(); playlist = false;
        ResultsPanel.Visibility = PlaylistHeader.Visibility = Visibility.Collapsed;
        DownloadsCard.Visibility = OperationPanel.Visibility;
        CollectionTitle.Text = "";
        FitContent();
        UpdateSelection();
    }

    private void RenderFound(MediaResult found)
    {
        items.Clear();
        resolvedLink = LinkBox.Text;
        playlist = found.IsPlaylist && found.Items.Count > 1;
        CollectionTitle.Text = playlist ? found.Title : "";
        foreach (var item in found.Items)
        {
            var choice = new SelectableItem(item, playlist);
            choice.PropertyChanged += (_, _) => UpdateSelection();
            items.Add(choice);
        }
        ResultsPanel.Visibility = Visibility.Visible;
        PlaylistHeader.Visibility = playlist ? Visibility.Visible : Visibility.Collapsed;
        FitContent();
        UpdateSelection();
        ClearStatus();
        if (items.Count > 0) ResultsList.ScrollIntoView(items[0]);
    }

    private static bool HasRemovedText(DependencyObject parent)
    {
        var text = parent is Button button ? button.Content?.ToString() : (parent as TextBlock)?.Text;
        if (text != null && (text.Contains("İndirme altyapısını güncelle", StringComparison.OrdinalIgnoreCase) ||
            text.Contains("YouTube", StringComparison.OrdinalIgnoreCase) || text.Contains("Instagram", StringComparison.OrdinalIgnoreCase) ||
            text.Contains("Geçmiş yalnızca bu oturumda gösterilir", StringComparison.OrdinalIgnoreCase))) return true;
        for (var i = 0; i < VisualTreeHelper.GetChildrenCount(parent); i++)
            if (HasRemovedText(VisualTreeHelper.GetChild(parent, i))) return true;
        return false;
    }

    private void ResultsList_PreviewMouseWheel(object sender, MouseWheelEventArgs e)
    {
        if (ResultsList.Template.FindName("PART_ScrollViewer", ResultsList) is not ScrollViewer scroller) return;
        // Keep wheel input inside the results at both ends of the playlist.
        e.Handled = true;
        var lines = SystemParameters.WheelScrollLines;
        var distance = lines < 0 ? scroller.ViewportHeight : lines * 16;
        scroller.ScrollToVerticalOffset(scroller.VerticalOffset - e.Delta / 120.0 * distance);
    }

    private void UpdateSelection()
    {
        var selected = items.Count(item => item.Selected);
        SelectionText.Text = playlist ? $"{items.Count} içerik • {selected} seçili" : "";
        SelectAllButton.Content = selected > 0 && selected == items.Count ? "Tümünü kaldır" : "Tümünü seç";
        var idle = cancellation == null && ControlsPanel.IsEnabled;
        ContentActionButton.Content = "İçerikleri bul";
        ContentActionButton.IsEnabled = idle && !string.IsNullOrWhiteSpace(LinkBox.Text);
        DownloadButton.Visibility = Visibility.Visible;
        DownloadButton.Content = playlist && selected > 0 ? $"{selected} içerik indir" : "İndir";
        DownloadButton.IsEnabled = idle && HasCurrentResults && selected > 0;
    }

    private void Mode_Changed(object sender, RoutedEventArgs e)
    {
        if (!initialized) return;
        settings = settings with { AudioMode = AudioMode.IsChecked == true };
        RefreshFormat(); SaveSettings();
    }

    private void RefreshFormat()
    {
        var audio = AudioMode.IsChecked == true;
        FormatBox.ItemsSource = Commands.Formats.Where(format => format.IsAudio == audio).ToArray();
        FormatBox.SelectedItem = Commands.Formats.FirstOrDefault(format => format.IsAudio == audio &&
            format.Value == (audio ? settings.AudioFormat : settings.VideoFormat)) ?? Commands.Formats.First(format => format.IsAudio == audio);
    }

    private void Format_Changed(object sender, SelectionChangedEventArgs e)
    {
        if (!initialized || FormatBox.SelectedItem is not MediaFormat format) return;
        settings = format.IsAudio ? settings with { AudioFormat = format.Value } : settings with { VideoFormat = format.Value };
        SaveSettings();
    }

    private void ChooseFolder_Click(object sender, RoutedEventArgs e)
    {
        var dialog = new OpenFolderDialog { Title = "İndirilen dosyaların kaydedileceği klasörü seç", Multiselect = false };
        if (Directory.Exists(settings.Folder)) dialog.InitialDirectory = settings.Folder;
        if (dialog.ShowDialog(this) != true) return;
        settings = settings with { Folder = dialog.FolderName };
        FolderPath.Text = settings.Folder;
        SaveSettings();
    }

    private void SaveSettings()
    {
        try { store.Save(settings); }
        catch (Exception error) when (error is IOException or UnauthorizedAccessException)
        { new NoticeWindow(this, "Tercihler kaydedilemedi", error.Message).ShowDialog(); }
    }

    private async Task DownloadAsync()
    {
        if (cancellation != null || !HasCurrentResults || FormatBox.SelectedItem is not MediaFormat format) return;
        var selected = items.Where(item => item.Selected).Select(item => item.Item).ToArray();
        if (selected.Length == 0) return;
        var folder = settings.Folder;
        operation = BusyAsync(async token =>
        {
            EnsureTools();
            Directory.CreateDirectory(folder);
            var succeeded = 0; var failed = 0;
            foreach (var item in selected)
            {
                token.ThrowIfCancellationRequested();
                var temporary = Path.Combine(data, "Temp", "download-" + Guid.NewGuid().ToString("N"));
                Directory.CreateDirectory(temporary);
                try
                {
                    var index = succeeded + failed + 1;
                    SetStatus($"{index} / {selected.Length} • İndiriliyor", item.Title);
                    var progress = new Progress<string>(line =>
                    {
                        if (!line.StartsWith(Commands.ProgressPrefix, StringComparison.Ordinal)) return;
                        var value = line[Commands.ProgressPrefix.Length..].Trim().TrimEnd('%');
                        if (double.TryParse(value, NumberStyles.Float, CultureInfo.InvariantCulture, out var percent))
                            SetStatus(percent >= 100 ? "Dönüştürülüyor / kapak ekleniyor" : $"{index} / {selected.Length} • İndiriliyor", item.Title,
                                percent >= 100 ? -1 : Math.Clamp(percent, 0, 99));
                    });
                    var output = await ProcessRunner.RunAsync(Path.Combine(tools, "yt-dlp.exe"), Commands.Download(item.Url, format, tools), temporary, token,
                        line => ((IProgress<string>)progress).Report(line));
                    var paths = output.Split('\n').Select(line => line.Trim()).Where(line => line.StartsWith(Commands.FilePrefix, StringComparison.Ordinal))
                        .Select(line => JsonSerializer.Deserialize<string>(line[Commands.FilePrefix.Length..]))
                        .Select(file => file == null ? null : Path.GetFullPath(file, temporary)).ToArray();
                    if (paths.Length == 0 || paths.Any(file => file == null || !OutputFiles.IsInside(file, temporary) || !File.Exists(file) || new FileInfo(file).Length == 0))
                        throw new InvalidOperationException("Tamamlanmış çıktı bulunamadı.");
                    foreach (var path in paths)
                    {
                        SetStatus("Klasöre kaydediliyor", Path.GetFileName(path));
                        var destination = await OutputFiles.CopyUniqueAsync(path!, folder, token);
                        Record("✓ " + Path.GetFileName(destination) + " — İndirildi");
                    }
                    succeeded++;
                }
                catch (OperationCanceledException) { throw; }
                catch (Exception error) { failed++; Record("✕ " + item.Title + " — " + Explain(error)); }
                finally
                {
                    // Only this operation's private staging folder; never the selected media folder.
                    try { Directory.Delete(temporary, recursive: true); } catch (IOException) { } catch (UnauthorizedAccessException) { }
                }
            }
            SetStatus(failed > 0 ? "Kısmen tamamlandı" : "Tamamlandı", $"{succeeded} içerik indirildi • {failed} hata", failed > 0 ? 0 : 100);
        });
        await operation;
    }

    private void Record(string value)
    {
        history.Insert(0, value);
        if (history.Count > 100) history.RemoveAt(history.Count - 1);
        HistoryText.Text = string.Join("\n\n", history);
        HistoryPanel.Visibility = Visibility.Visible;
    }

    private async Task BusyAsync(Func<CancellationToken, Task> work)
    {
        using var source = new CancellationTokenSource();
        cancellation = source;
        SetBusyControls(true);
        try { await work(source.Token); }
        catch (OperationCanceledException) { SetStatus("İptal edildi", "İşlem durduruldu. Tamamlanan dosyalar korunur.", 0); }
        catch (Exception error) { SetStatus("İşlem tamamlanamadı", Explain(error), 0); ShowError(error); }
        finally
        {
            cancellation = null;
            SetBusyControls(false);
            DownloadProgress.IsIndeterminate = false;
            UpdateSelection();
        }
    }

    private void SetBusyControls(bool busy)
    {
        ControlsPanel.IsEnabled = ResultsPanel.IsEnabled = PreferencesPanel.IsEnabled = !busy;
        UpdateSelection();
        CancelButton.IsEnabled = busy;
    }

    private void EnsureTools()
    {
        foreach (var name in new[] { "yt-dlp.exe", "ffmpeg.exe", "ffprobe.exe", "deno.exe" })
            if (!File.Exists(Path.Combine(tools, name))) throw new FileNotFoundException("İndirme altyapısı eksik: " + name + ". Setup ile yeniden kur.");
    }

    private void Cancel_Click(object sender, RoutedEventArgs e) { cancellation?.Cancel(); CancelButton.IsEnabled = false; }
    private void SetStatus(string status, string? detail, double progress = -1)
    {
        OperationPanel.Visibility = Visibility.Visible;
        DownloadsCard.Visibility = Visibility.Visible;
        DownloadsHeading.Text = items.Count == 0 ? "İşlem durumu" : "Bulunan içerikler";
        StatusText.Text = status; DetailText.Text = detail ?? "";
        ProgressText.Text = progress > 0 ? $"%{progress:0}" : "";
        DownloadProgress.IsIndeterminate = progress < 0;
        if (progress >= 0) DownloadProgress.Value = progress;
    }

    private void ClearStatus()
    {
        OperationPanel.Visibility = Visibility.Collapsed;
        DownloadsCard.Visibility = items.Count == 0 ? Visibility.Collapsed : Visibility.Visible;
        DownloadsHeading.Text = "Bulunan içerikler";
        StatusText.Text = DetailText.Text = ProgressText.Text = "";
        DownloadProgress.IsIndeterminate = false;
        DownloadProgress.Value = 0;
    }

    private static string Explain(Exception error)
    {
        var message = error.Message;
        if (message.Contains("Unsupported URL", StringComparison.OrdinalIgnoreCase)) return PlatformPolicy.Error;
        if (message.Contains("429")) return "Platform çok fazla istek aldı. Bir süre sonra yeniden dene.";
        if (message.Contains("403") || message.Contains("sign in", StringComparison.OrdinalIgnoreCase) || message.Contains("login", StringComparison.OrdinalIgnoreCase))
            return "Platform erişimi reddetti veya giriş istiyor. Halka açık başka bir bağlantı dene; indirme altyapısını güncelle.";
        return message.Length > 1800 ? message[^1800..] : message;
    }

    private void ShowError(Exception error) => new NoticeWindow(this, "İşlem tamamlanamadı", Explain(error)).ShowDialog();

    private async void Window_Closing(object? sender, CancelEventArgs e)
    {
        if (closing) return;
        if (cancellation == null) return;
        e.Cancel = true;
        var prompt = new NoticeWindow(this, "İndirX kapatılsın mı?",
            "Devam eden işlem iptal edilecek. Tamamlanan dosyalar korunacak.", "İptal et ve kapat");
        if (prompt.ShowDialog() != true) return;
        closing = true;
        // The operation may have completed while the confirmation was open.
        cancellation?.Cancel();
        if (operation is not { IsCompleted: false } pending)
        {
            e.Cancel = false;
            return;
        }
        await pending;
        Close();
    }
}
