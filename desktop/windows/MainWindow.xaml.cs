using Microsoft.Web.WebView2.Core;
using System.Diagnostics;
using System.IO;
using System.Net;
using System.Text.Json;
using System.Windows;
using System.Windows.Controls;

namespace IRKhatary.Windows;

public partial class MainWindow : Window
{
    private string? _adapter;
    private string[]? _previousDns;
    private string[] _currentDns = ["1.1.1.1", "1.0.0.1"];
    private DateTime _connectedAt;
    private bool _connected;
    private readonly string _profile = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "IR_Khatary", "WebView2");

    public MainWindow()
    {
        InitializeComponent();
        Loaded += async (_, _) => await InitializeBrowser();
        Closing += (_, _) => { if (_connected) RestoreDns(); };
    }

    private async Task InitializeBrowser()
    {
        try
        {
            Directory.CreateDirectory(_profile);
            var env = await CoreWebView2Environment.CreateAsync(null, _profile);
            await Browser.EnsureCoreWebView2Async(env);
            Browser.CoreWebView2.Settings.AreDefaultContextMenusEnabled = false;
            Browser.CoreWebView2.Settings.AreDevToolsEnabled = false;
            Browser.CoreWebView2.WebMessageReceived += OnWebMessage;
            Browser.CoreWebView2.NavigationCompleted += async (_, _) => await InjectWindowsBridge();
            var page = Path.Combine(AppContext.BaseDirectory, "wwwroot", "index.html");
            if (!File.Exists(page)) throw new FileNotFoundException("فایل رابط اصلی در بسته ویندوز پیدا نشد.", page);
            Browser.Source = new Uri(page);
        }
        catch (Exception ex)
        {
            Browser.Visibility = Visibility.Collapsed;
            MissingRuntime.Visibility = Visibility.Visible;
            MessageBox.Show("راه‌اندازی رابط وب ناموفق بود:\n" + ex.Message, "IR_Khatary DNS", MessageBoxButton.OK, MessageBoxImage.Warning);
        }
    }

    private async Task InjectWindowsBridge()
    {
        var script = """
        (() => {
          const send = (action, data={}) => window.chrome.webview.postMessage({action, ...data});
          window.AndroidApp = {
            connect:(a,b)=>send('connect',{a,b}),
            connectDoH:()=>send('connect',{a:'1.1.1.1',b:'1.0.0.1',doh:true}),
            disconnect:()=>send('disconnect'),
            getVpnState:()=>window.__irkState || 'false|0||',
            scanDns:(address)=>send('scanDns',{address}),
            scanCloudflareDoh:()=>send('scanDns',{address:'1.1.1.1',doh:true}),
            getInstallId:()=> 'Windows',
            getPubgIcon:()=> '',
            launchPubg:()=>window.open('https://store.steampowered.com/app/578080/','_blank'),
            openUrl:(url)=>send('openUrl',{url}),
            openAdUrl:(url)=>send('openUrl',{url}),
            setGameOptimization:()=>{},
            setNotificationsEnabled:()=>{}
          };
          const hideAndroidOnly = () => {
            ['gfxPage','ipadPage','gameTurboPage'].forEach(id=>{const e=document.getElementById(id);if(e)e.remove();});
            document.querySelectorAll('.quick-actions').forEach(e=>e.remove());
            document.querySelectorAll('button').forEach(b=>{
              const t=(b.innerText||'').toLowerCase();
              if(t.includes('120fps')||t.includes('120 fps')||t.includes('ipad view')||t.includes('game turbo')) b.remove();
            });
            document.querySelectorAll('[onclick]').forEach(e=>{
              const a=e.getAttribute('onclick')||'';
              if(/openGfx|openIpadView|openGameTurbo/.test(a)) e.remove();
            });
          };
          hideAndroidOnly();
          window.__irkWindows=true;\n          setTimeout(()=>{try{window.scanAll?.(true);window.syncVpnState?.();}catch(e){}},250);
        })();
        """;
        await Browser.CoreWebView2.ExecuteScriptAsync(script);
    }

    private async void OnWebMessage(object? sender, CoreWebView2WebMessageReceivedEventArgs e)
    {
        try
        {
            using var doc = JsonDocument.Parse(e.WebMessageAsJson);
            var root = doc.RootElement;
            var action = root.GetProperty("action").GetString();
            switch (action)
            {
                case "connect":
                    var a = root.TryGetProperty("a", out var av) ? av.GetString() : "1.1.1.1";
                    var b = root.TryGetProperty("b", out var bv) ? bv.GetString() : "1.0.0.1";
                    await ApplyDns(a ?? "1.1.1.1", b ?? "1.0.0.1");\n                    if (root.TryGetProperty("doh", out _)) await Browser.CoreWebView2.ExecuteScriptAsync("document.getElementById('detail') && (document.getElementById('detail').innerText='در ویندوز DNS کلادفلر اعمال شد؛ DoH اختصاصی در این نسخه فعال نیست.');");
                    break;
                case "disconnect":
                    RestoreDns();
                    break;
                case "scanDns":
                    var address = root.TryGetProperty("address", out var ad) ? ad.GetString() : "1.1.1.1";
                    var (ok, ms) = await ProbeDns(address ?? "1.1.1.1");
                    await Browser.CoreWebView2.ExecuteScriptAsync($"window.onDnsScanResult?.({JsonSerializer.Serialize(address)}, {(ok ? "true" : "false")}, {ms});");
                    if (root.TryGetProperty("doh", out _))
                        await Browser.CoreWebView2.ExecuteScriptAsync($"window.onDohPingResult?.({(ok ? "true" : "false")}, {ms});");
                    break;
                case "openUrl":
                    var url = root.TryGetProperty("url", out var uv) ? uv.GetString() : null;
                    if (Uri.TryCreate(url, UriKind.Absolute, out var uri) && uri.Scheme == Uri.UriSchemeHttps)
                        Process.Start(new ProcessStartInfo(uri.ToString()) { UseShellExecute = true });
                    break;
            }
        }
        catch (Exception ex) { SetPageError(ex.Message); }
    }

    private async Task ApplyDns(string first, string second)
    {
        try
        {
            var adapters = await RunPowerShell("Get-NetAdapter | Where-Object Status -eq 'Up' | Select-Object -ExpandProperty Name");
            var list = adapters.Split(new[] { '\r','\n' }, StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries);
            if (list.Length == 0) throw new InvalidOperationException("کارت شبکه فعال پیدا نشد.");
            _adapter ??= list.FirstOrDefault(x => x.Contains("Wi-Fi", StringComparison.OrdinalIgnoreCase) || x.Contains("Wireless", StringComparison.OrdinalIgnoreCase)) ?? list[0];
            if (_previousDns is null)
            {
                var old = await RunPowerShell($"(Get-DnsClientServerAddress -InterfaceAlias '{EscapePs(_adapter)}' -AddressFamily IPv4).ServerAddresses -join ','");
                _previousDns = old.Split(',', StringSplitOptions.RemoveEmptyEntries | StringSplitOptions.TrimEntries);
            }
            _currentDns = [first, second];
            await RunPowerShell($"Set-DnsClientServerAddress -InterfaceAlias '{EscapePs(_adapter)}' -ServerAddresses @('{EscapePs(first)}','{EscapePs(second)}'); Clear-DnsClientCache");
            _connected = true; _connectedAt = DateTime.UtcNow;
            await UpdatePageState(true, 0, first, second);
        }
        catch (Exception ex) { SetPageError("اعمال DNS ناموفق بود: " + ex.Message); }
    }

    private void RestoreDns()
    {
        if (!_connected || string.IsNullOrWhiteSpace(_adapter)) return;
        try
        {
            if (_previousDns is { Length: > 0 })
                RunPowerShell($"Set-DnsClientServerAddress -InterfaceAlias '{EscapePs(_adapter)}' -ServerAddresses @({string.Join(",", _previousDns.Select(x => "'" + EscapePs(x) + "'"))}); Clear-DnsClientCache").GetAwaiter().GetResult();
            else
                RunPowerShell($"Set-DnsClientServerAddress -InterfaceAlias '{EscapePs(_adapter)}' -ResetServerAddresses; Clear-DnsClientCache").GetAwaiter().GetResult();
        }
        catch { }
        _connected = false; _previousDns = null;
        _ = UpdatePageState(false, 0, "", "");
    }

    private async Task UpdatePageState(bool active, long elapsed, string a, string b)
    {
        var ms = active ? (long)(DateTime.UtcNow - _connectedAt).TotalMilliseconds : elapsed;
        var raw = $"{active.ToString().ToLowerInvariant()}|{ms}|{a}|{b}";
        await Browser.CoreWebView2.ExecuteScriptAsync($"window.__irkState={JsonSerializer.Serialize(raw)};window.syncVpnState?.();");
    }

    private async Task<(bool ok, int ms)> ProbeDns(string address)
    {
        var sw = Stopwatch.StartNew();
        try
        {
            var output = await RunPowerShell($"Resolve-DnsName example.com -Server '{EscapePs(address)}' -DnsOnly -QuickTimeout | Out-Null; 'OK'");
            return (output.Contains("OK", StringComparison.Ordinal), (int)sw.ElapsedMilliseconds);
        }
        catch { return (false, -1); }
    }

    private static async Task<string> RunPowerShell(string command)
    {
        var psi = new ProcessStartInfo("powershell.exe", "-NoProfile -NonInteractive -ExecutionPolicy Bypass -Command " + QuoteArg(command))
        { UseShellExecute = false, RedirectStandardOutput = true, RedirectStandardError = true, CreateNoWindow = true };
        using var p = Process.Start(psi) ?? throw new InvalidOperationException("PowerShell را نمی‌توان اجرا کرد.");
        var stdout = await p.StandardOutput.ReadToEndAsync();
        var stderr = await p.StandardError.ReadToEndAsync();
        await p.WaitForExitAsync();
        if (p.ExitCode != 0) throw new InvalidOperationException(string.IsNullOrWhiteSpace(stderr) ? stdout : stderr);
        return stdout.Trim();
    }

    private static string QuoteArg(string value) => "\"" + value.Replace("\\", "\\\\").Replace("\"", "\\\"") + "\"";
    private static string EscapePs(string value) => value.Replace("'", "''");

    private void SetPageError(string message)
    {
        if (Browser.CoreWebView2 is null) return;
        var safe = JsonSerializer.Serialize(message);
        _ = Browser.CoreWebView2.ExecuteScriptAsync($"if(window.showError)showError({safe});");
    }

    private void InstallRuntime_Click(object sender, RoutedEventArgs e) =>
        Process.Start(new ProcessStartInfo("https://developer.microsoft.com/microsoft-edge/webview2/") { UseShellExecute = true });
}