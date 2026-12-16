using Microsoft.Web.WebView2.WinForms;

namespace WebApp;

internal sealed class MainForm : Form
{
    private readonly WebView2 _web;

    public MainForm()
    {
        Text = AppConfig.Name;
        Width = 1100;
        Height = 800;
        StartPosition = FormStartPosition.CenterScreen;

        _web = new WebView2 { Dock = DockStyle.Fill };
        Controls.Add(_web);
        Load += async (_, _) => await StartAsync();
    }

    private async Task StartAsync()
    {
        try
        {
            await _web.EnsureCoreWebView2Async();
            _web.CoreWebView2.Settings.IsStatusBarEnabled = false;
            _web.Source = new Uri(AppConfig.Url);
        }
        catch (Exception ex)
        {
            MessageBox.Show(
                "화면을 여는 데 실패했습니다.\n\n" +
                "Microsoft Edge WebView2 런타임이 필요합니다. (Windows 10/11은 보통 이미 설치되어 있습니다.)\n\n" +
                ex.Message,
                AppConfig.Name,
                MessageBoxButtons.OK,
                MessageBoxIcon.Error);
        }
    }
}
