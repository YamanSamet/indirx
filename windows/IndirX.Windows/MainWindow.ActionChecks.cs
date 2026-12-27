using System.Windows;
using IndirX.Core;

namespace IndirX.Windows;

public partial class MainWindow
{
    // Exercise the actual TextChanged, result renderer and selection handlers.
    // No clipboard changes, settings writes or network/download requests.
    private bool ContentActionFlowMatches(string? detectedPreview)
    {
        if (items.Count != 0 || history.Count != 0 || cancellation != null) return false;
        var originalText = LinkBox.Text;
        var originalFormat = FormatBox.SelectedItem;
        var originalSettings = settings;
        const string firstLink = "https://www.youtube.com/watch?v=BaW_jenozKc";
        const string nextLink = "https://www.youtube.com/playlist?list=PLornekGezi";
        var single = new MediaResult("Rize", [new MediaItem("Rize · Çay bahçelerinde sabah", firstLink, "8:24")], false);
        var collection = new MediaResult("Karadeniz rotası", [
            new MediaItem("Rize · Çay bahçelerinde sabah", firstLink, "8:24"),
            new MediaItem("Trabzon · Sümela’ya giden yol", firstLink, "12:05"),
            new MediaItem("Artvin · Karagöl’de gün batımı", firstLink, "6:48")
        ], true);
        bool ButtonMatches(string caption, bool enabled) =>
            ContentActionButton.Content?.ToString() == caption && ContentActionButton.IsEnabled == enabled;
        bool DownloadMatches(bool visible, bool enabled, string caption = "İndir") => DownloadButton.Content?.ToString() == caption &&
            DownloadButton.Visibility == (visible ? Visibility.Visible : Visibility.Collapsed) && DownloadButton.IsEnabled == enabled;
        bool Cleared() => items.Count == 0 && resolvedLink == null && !playlist &&
            ResultsPanel.Visibility == Visibility.Collapsed && DownloadsCard.Visibility == Visibility.Collapsed &&
            OperationPanel.Visibility == Visibility.Collapsed && !HasCurrentResults;
        try
        {
            if (!ContentActionButton.IsDescendantOf(LinkCard) || ContentActionButton.IsDescendantOf(PreferencesCard) ||
                DownloadButton.Parent != FooterPanel || VersionText.Parent != FooterPanel ||
                FooterPanel.Children.IndexOf(DownloadButton) >= FooterPanel.Children.IndexOf(VersionText)) return false;
            LinkBox.Text = "";
            if (!ButtonMatches("İçerikleri bul", false) || !DownloadMatches(true, false)) return false;
            LinkBox.Text = firstLink;
            if (!ButtonMatches("İçerikleri bul", true) || !Cleared()) return false;
            CompleteFind(single, linkRevision);
            if (!HasCurrentResults || !ButtonMatches("İçerikleri bul", true) || !DownloadMatches(true, true) || !items.Single().Selected) return false;
            UpdateLayout();
            if (detectedPreview != null)
                SaveThemePreview(detectedPreview.Replace(".detected.png", ".single.png"));

            SetStatus("Tamamlandı", "Örnek işlem", 100);
            var staleRevision = linkRevision;
            LinkBox.Clear();
            if (!Cleared() || !ButtonMatches("İçerikleri bul", false) || !DownloadMatches(true, false)) return false;
            LinkBox.Text = firstLink;
            CompleteFind(single, staleRevision);
            if (!Cleared() || !ButtonMatches("İçerikleri bul", true) || !DownloadMatches(true, false)) return false;

            LinkBox.Text = nextLink;
            if (!Cleared() || !ButtonMatches("İçerikleri bul", true)) return false;
            CompleteFind(collection, linkRevision);
            if (!HasCurrentResults || !ButtonMatches("İçerikleri bul", true) || !DownloadMatches(true, false) || items.Any(item => item.Selected)) return false;
            items[0].Selected = true;
            if (!ButtonMatches("İçerikleri bul", true) || !DownloadMatches(true, true, "1 içerik indir")) return false;
            items[2].Selected = true;
            UpdateLayout();
            if (LinkHint.IsVisible || !CollectionTitle.IsVisible || DownloadsHeading.IsVisible || !DownloadMatches(true, true, "2 içerik indir")) return false;
            if (detectedPreview != null)
                SaveThemePreview(detectedPreview.Replace(".detected.png", ".selection.png"));
            SelectAll_Click(this, new RoutedEventArgs());
            if (!items.All(item => item.Selected) || !DownloadMatches(true, true, "3 içerik indir")) return false;
            SelectAll_Click(this, new RoutedEventArgs());
            if (items.Any(item => item.Selected) || !DownloadMatches(true, false) || !ButtonMatches("İçerikleri bul", true)) return false;
            items[0].Selected = true;
            SetBusyControls(true);
            if (ContentActionButton.IsEnabled || DownloadButton.IsEnabled || LinkBox.IsEnabled) return false;
            SetBusyControls(false);
            if (!ButtonMatches("İçerikleri bul", true) || !DownloadMatches(true, true, "1 içerik indir")) return false;

            var longer = collection.Items.Concat(new[] {
                new MediaItem("Ordu · Boztepe’den manzaralar", firstLink, "7:24"),
                new MediaItem("Giresun · Kuzalan Şelalesi", firstLink, "8:24"),
                new MediaItem("Sinop · Hamsilos Koyu", firstLink, "9:24"),
                new MediaItem("Samsun · Kızılırmak Deltası", firstLink, "10:24"),
                new MediaItem("Gümüşhane · Karaca Mağarası", firstLink, "11:24"),
                new MediaItem("Düzce · Güzeldere Şelalesi", firstLink, "12:24"),
                new MediaItem("Bolu · Yedigöller’de sonbahar", firstLink, "13:24"),
                new MediaItem("Bartın · Amasra’da bir gün", firstLink, "14:24"),
                new MediaItem("Kastamonu · Valla Kanyonu", firstLink, "15:24")
            }).ToArray();
            CompleteFind(new MediaResult(collection.Title, longer, true), linkRevision);
            items[0].Selected = items[6].Selected = true;
            UpdateLayout();
            if (!LayoutMatchesRequest() || !PlaylistScrollMatches(detectedPreview) ||
                !FormatBox.IsEnabled || !items[0].Selected || !items[6].Selected ||
                !DownloadMatches(true, true, "2 içerik indir")) return false;
            if (detectedPreview != null) SaveThemePreview(detectedPreview.Replace(".detected.png", ".long.png"));

            // Replacing text directly (Ctrl+A / paste), not only clearing first,
            // must invalidate the playlist and return to finding new content.
            LinkBox.Text = "desteklenmeyen bağlantı";
            if (!Cleared() || !ButtonMatches("İçerikleri bul", true)) return false;
            LinkBox.Text = "   ";
            if (!Cleared() || !ButtonMatches("İçerikleri bul", false)) return false;
            LinkBox.Text = "https://www.instagram.com/reel/example/";
            if (!Cleared() || !ButtonMatches("İçerikleri bul", true)) return false;
            return settings == originalSettings && FormatBox.SelectedItem == originalFormat;
        }
        finally
        {
            SetBusyControls(false);
            LinkBox.Text = originalText;
            ResetFound(); ClearStatus(); UpdateLayout();
        }
    }
}
