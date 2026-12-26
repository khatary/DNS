# IR_Khatary DNS - Windows 10/11
# Native WPF gaming interface. Applies DNS to the selected Windows adapter.
# Run as Administrator. DNS client only; not a VPN or UDP gaming tunnel.
Add-Type -AssemblyName PresentationFramework
Add-Type -AssemblyName PresentationCore
Add-Type -AssemblyName WindowsBase
$ErrorActionPreference = 'Stop'

[xml]$xaml = @'
<Window xmlns="http://schemas.microsoft.com/winfx/2006/xaml/presentation"
        xmlns:x="http://schemas.microsoft.com/winfx/2006/xaml"
        Title="IR_Khatary DNS" Width="470" Height="790" MinWidth="420" MinHeight="700"
        WindowStartupLocation="CenterScreen" ResizeMode="CanResize"
        Background="#04050D" Foreground="#F5F7FF" FontFamily="Segoe UI">
  <Window.Resources>
    <LinearGradientBrush x:Key="PanelBrush" StartPoint="0,0" EndPoint="1,1">
      <GradientStop Color="#1B2566" Offset="0"/><GradientStop Color="#0A1030" Offset="1"/>
    </LinearGradientBrush>
    <Style x:Key="PanelStyle" TargetType="Border">
      <Setter Property="CornerRadius" Value="17"/><Setter Property="BorderBrush" Value="#354B9C"/>
      <Setter Property="BorderThickness" Value="1"/><Setter Property="Background" Value="{StaticResource PanelBrush}"/>
      <Setter Property="Padding" Value="14"/><Setter Property="Margin" Value="0,6"/>
    </Style>
    <Style x:Key="ActionButton" TargetType="Button">
      <Setter Property="Foreground" Value="White"/><Setter Property="Background" Value="#14234B"/>
      <Setter Property="BorderBrush" Value="#287FB7"/><Setter Property="BorderThickness" Value="1"/>
      <Setter Property="Padding" Value="12,9"/><Setter Property="FontWeight" Value="Bold"/>
      <Setter Property="Cursor" Value="Hand"/><Setter Property="Margin" Value="3"/>
    </Style>
  </Window.Resources>
  <Grid Margin="13">
    <Grid.RowDefinitions><RowDefinition Height="Auto"/><RowDefinition Height="Auto"/><RowDefinition Height="*"/><RowDefinition Height="Auto"/></Grid.RowDefinitions>
    <Border Grid.Row="0" Style="{StaticResource PanelStyle}" Padding="12">
      <Grid><Grid.ColumnDefinitions><ColumnDefinition Width="*"/><ColumnDefinition Width="Auto"/></Grid.ColumnDefinitions>
        <StackPanel Orientation="Horizontal">
          <Border Width="43" Height="43" CornerRadius="12" Background="#101B42" BorderBrush="#00C8FF" BorderThickness="1">
            <TextBlock Text="🎮" FontSize="24" HorizontalAlignment="Center" VerticalAlignment="Center"/>
          </Border>
          <StackPanel Margin="11,0,0,0" VerticalAlignment="Center">
            <TextBlock Text="IR_KHATARY" FontSize="21" FontWeight="Black" Foreground="#55DFFF"/>
            <TextBlock Text="DNS  •  GAMING NETWORK" FontSize="9" Foreground="#91A5DC"/>
          </StackPanel>
        </StackPanel>
        <Button x:Name="ThemeButton" Grid.Column="1" Content="☼" Width="40" Height="38" FontSize="18" Style="{StaticResource ActionButton}"/>
      </Grid>
    </Border>
    <Border Grid.Row="1" Style="{StaticResource PanelStyle}" Padding="10">
      <Grid><Grid.ColumnDefinitions><ColumnDefinition/><ColumnDefinition/><ColumnDefinition/></Grid.ColumnDefinitions>
        <Button x:Name="DnsTab" Content="DNS" Style="{StaticResource ActionButton}" BorderBrush="#00D9FF"/>
        <Button x:Name="GamingTab" Grid.Column="1" Content="SERVER GAMING" Style="{StaticResource ActionButton}"/>
        <Button Grid.Column="2" Content="VIP  •  SOON" IsEnabled="False" Opacity=".55" Style="{StaticResource ActionButton}"/>
      </Grid>
    </Border>
    <ScrollViewer Grid.Row="2" VerticalScrollBarVisibility="Auto">
      <StackPanel>
        <Border Style="{StaticResource PanelStyle}" Padding="14">
          <StackPanel>
            <TextBlock Text="WINDOWS GAMING DNS" Foreground="#AAB9F1" FontSize="11" FontWeight="Bold" HorizontalAlignment="Center"/>
            <Button x:Name="ConnectButton" Width="164" Height="164" Margin="0,18,0,12" Background="#09244A" BorderBrush="#00BFFF" BorderThickness="5" Foreground="#EAFBFF" FontSize="20" FontWeight="Bold" HorizontalAlignment="Center">
              <Button.Template><ControlTemplate TargetType="Button"><Grid>
                <Ellipse Fill="#07162E" Stroke="#00BFFF" StrokeThickness="5"/>
                <Ellipse Margin="9" Stroke="#6B45FF" StrokeThickness="2"/>
                <StackPanel VerticalAlignment="Center" HorizontalAlignment="Center">
                  <TextBlock Text="⏻" FontSize="53" HorizontalAlignment="Center"/>
                  <TextBlock Text="CONNECT" FontSize="13" FontWeight="Bold" HorizontalAlignment="Center"/>
                </StackPanel>
              </Grid></ControlTemplate></Button.Template>
            </Button>
            <TextBlock x:Name="StatusText" Text="آماده اتصال" FontSize="19" FontWeight="Bold" Foreground="#BFCBFF" HorizontalAlignment="Center"/>
            <TextBlock x:Name="DetailText" Text="یک کارت شبکه و DNS انتخاب کن" FontSize="11" Foreground="#91A5DC" Margin="0,5,0,0" HorizontalAlignment="Center" TextWrapping="Wrap"/>
          </StackPanel>
        </Border>
        <Border Style="{StaticResource PanelStyle}">
          <StackPanel>
            <TextBlock Text="NETWORK ADAPTER" Foreground="#6EDFFF" FontWeight="Bold" FontSize="11" Margin="0,0,0,7"/>
            <ComboBox x:Name="AdapterBox" Height="36" FontSize="13" Padding="6" Background="#101A3A" Foreground="#111827"/>
            <TextBlock Text="DNS SERVER" Foreground="#6EDFFF" FontWeight="Bold" FontSize="11" Margin="0,13,0,7"/>
            <ComboBox x:Name="DnsBox" Height="36" FontSize="13" Padding="6" Background="#101A3A" Foreground="#111827"/>
            <TextBlock Text="Cloudflare: 1.1.1.1 / 1.0.0.1     •     Google: 8.8.8.8 / 8.8.4.4" Foreground="#9BAAD8" FontSize="10" Margin="0,8,0,0" TextWrapping="Wrap"/>
            <Button x:Name="ApplyButton" Content="APPLY DNS" Height="42" Margin="0,13,0,0" Style="{StaticResource ActionButton}" Background="#075B73"/>
            <Button x:Name="ResetButton" Content="RESTORE AUTOMATIC DNS (DHCP)" Height="38" Style="{StaticResource ActionButton}"/>
          </StackPanel>
        </Border>
        <Border Style="{StaticResource PanelStyle}" Padding="12">
          <StackPanel>
            <TextBlock Text="IR_KHATARY  •  WINDOWS EDITION" Foreground="#62DFFF" FontWeight="Bold" FontSize="11"/>
            <TextBlock Text="این نسخه تنظیمات DNS ویندوز را تغییر می‌دهد؛ تونل VPN یا مسیریابی UDP بازی نیست و کاهش پینگ را تضمین نمی‌کند." Foreground="#A8B5DC" FontSize="11" TextWrapping="Wrap" Margin="0,7,0,0"/>
          </StackPanel>
        </Border>
      </StackPanel>
    </ScrollViewer>
    <TextBlock Grid.Row="3" Text="IR_KHATARY  |  WINDOWS 10 / 11" Foreground="#6174AA" FontSize="9" HorizontalAlignment="Center" Margin="0,8,0,2"/>
  </Grid>
</Window>
'@

$reader = New-Object System.Xml.XmlNodeReader $xaml
$window = [Windows.Markup.XamlReader]::Load($reader)
$names = 'AdapterBox','DnsBox','ConnectButton','ApplyButton','ResetButton','StatusText','DetailText','ThemeButton','DnsTab','GamingTab'
foreach ($name in $names) { Set-Variable -Name $name -Value $window.FindName($name) }

$dnsOptions = @(
  [pscustomobject]@{Name='Cloudflare'; Servers=@('1.1.1.1','1.0.0.1')},
  [pscustomobject]@{Name='Google'; Servers=@('8.8.8.8','8.8.4.4')},
  [pscustomobject]@{Name='Automatic (DHCP)'; Servers=@()}
)
foreach ($d in $dnsOptions) { [void]$DnsBox.Items.Add($d.Name) }
$DnsBox.SelectedIndex = 0

function Refresh-Adapters {
  $AdapterBox.Items.Clear()
  Get-NetAdapter | Where-Object Status -eq 'Up' | Sort-Object Name | ForEach-Object { [void]$AdapterBox.Items.Add($_.Name) }
  if ($AdapterBox.Items.Count -gt 0) { $AdapterBox.SelectedIndex = 0 }
}
function Set-Status([string]$main,[string]$detail,[string]$color='#BFCBFF') {
  $StatusText.Text=$main
  $StatusText.Foreground=[Windows.Media.BrushConverter]::new().ConvertFromString($color)
  $DetailText.Text=$detail
}
function Apply-SelectedDns {
  if (-not (Test-Path 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Policies\System')) { throw 'Administrator access is required.' }
  if (-not $AdapterBox.SelectedItem) { throw 'No active network adapter was selected.' }
  $adapter=[string]$AdapterBox.SelectedItem
  $choice=$dnsOptions[$DnsBox.SelectedIndex]
  if ($choice.Servers.Count -eq 0) {
    Set-DnsClientServerAddress -InterfaceAlias $adapter -ResetServerAddresses
    Set-Status 'DNS روی حالت خودکار قرار گرفت' "$adapter  •  DHCP" '#2EFFA7'
  } else {
    Set-DnsClientServerAddress -InterfaceAlias $adapter -ServerAddresses $choice.Servers
    Clear-DnsClientCache
    Set-Status 'DNS با موفقیت اعمال شد' "$adapter  •  $($choice.Name): $($choice.Servers -join ' / ')" '#2EFFA7'
  }
}
$ApplyButton.Add_Click({
  try { Apply-SelectedDns } catch { Set-Status 'خطا در اعمال DNS' $_.Exception.Message '#FF667A' }
})
$ConnectButton.Add_Click({
  try { Apply-SelectedDns } catch { Set-Status 'اتصال انجام نشد' $_.Exception.Message '#FF667A' }
})
$ResetButton.Add_Click({
  try {
    if (-not $AdapterBox.SelectedItem) { throw 'ابتدا کارت شبکه را انتخاب کن.' }
    Set-DnsClientServerAddress -InterfaceAlias ([string]$AdapterBox.SelectedItem) -ResetServerAddresses
    Clear-DnsClientCache
    Set-Status 'DNS خودکار بازیابی شد' ([string]$AdapterBox.SelectedItem) '#2EFFA7'
  } catch { Set-Status 'خطا' $_.Exception.Message '#FF667A' }
})
$ThemeButton.Add_Click({
  if ($window.Background.ToString() -eq '#FF04050D') {
    $window.Background=[Windows.Media.BrushConverter]::new().ConvertFromString('#E9F1FF')
    $window.Foreground=[Windows.Media.BrushConverter]::new().ConvertFromString('#101A3A')
    $ThemeButton.Content='☾'
  } else {
    $window.Background=[Windows.Media.BrushConverter]::new().ConvertFromString('#04050D')
    $window.Foreground=[Windows.Media.BrushConverter]::new().ConvertFromString('#F5F7FF')
    $ThemeButton.Content='☼'
  }
})
$DnsTab.Add_Click({ $DnsBox.SelectedIndex=0; Set-Status 'حالت DNS' 'سرور DNS موردنظر را انتخاب کن.' })
$GamingTab.Add_Click({ $DnsBox.SelectedIndex=0; Set-Status 'حالت Server Gaming' 'در حال حاضر از DNS انتخاب‌شده ویندوز استفاده می‌شود.' })
try { Refresh-Adapters } catch { Set-Status 'خطا در شناسایی شبکه' $_.Exception.Message '#FF667A' }
$window.ShowDialog() | Out-Null
