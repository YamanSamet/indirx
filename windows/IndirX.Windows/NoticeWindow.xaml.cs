using System.Windows;

namespace IndirX.Windows;

public partial class NoticeWindow : Window
{
    public NoticeWindow(Window? owner, string title, string message, string? action = null)
    {
        InitializeComponent();
        if (owner != null) Owner = owner;
        else WindowStartupLocation = WindowStartupLocation.CenterScreen;
        Title = title;
        Message.Text = message;
        Accept.Content = action ?? "Tamam";
        // Escape, the caption close button and an unintentional Enter must
        // never approve an update or stop a running download.
        if (action == null)
        {
            Cancel.Visibility = Visibility.Collapsed;
            Cancel.IsDefault = false;
            Accept.IsDefault = Accept.IsCancel = true;
        }
    }

    protected override void OnSourceInitialized(EventArgs e)
    {
        base.OnSourceInitialized(e);
        NativeChrome.Apply(this);
    }

    private void Dismiss_Click(object sender, RoutedEventArgs e) => Close();
    private void Accept_Click(object sender, RoutedEventArgs e) => DialogResult = true;
}
