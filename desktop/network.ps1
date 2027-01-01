param(
    [ValidateSet('Inspect','Request','Permit')][string]$Mode = 'Inspect',
    [ValidateRange(1024,65535)][int]$Port, [int]$ServerId, [int]$PanelId, [int]$Nic,
    [guid]$Profile, [ipaddress]$LocalIP, [ipaddress]$Phone
)
$ErrorActionPreference = 'Stop'
[Console]::OutputEncoding = [Text.UTF8Encoding]::new($false)

function Get-BedsideInterfaces {
    $cards = @(Get-NetAdapter -Physical | Where-Object Status -eq 'Up')
    foreach ($net in Get-NetConnectionProfile | Where-Object NetworkCategory -eq 'Private') {
        $card = $cards | Where-Object ifIndex -eq $net.InterfaceIndex
        if (!$card) { continue }
        foreach ($ip in Get-NetIPAddress -InterfaceIndex $card.ifIndex -AddressFamily IPv4 -AddressState Preferred -ErrorAction SilentlyContinue) {
            if ($ip.SkipAsSource -or $ip.IPAddress -notmatch '^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)') { continue }
            [pscustomobject]@{ nic=$card.ifIndex; name=$card.Name; profile=([guid]$net.InstanceID).ToString()
                address=$ip.IPAddress; prefix=$ip.PrefixLength }
        }
    }
}

if ($Mode -eq 'Inspect') {
    $session = [Diagnostics.Process]::GetCurrentProcess().SessionId
    $running = @(Get-Process -Name Roon -ErrorAction SilentlyContinue | Where-Object SessionId -eq $session)
    foreach ($app in $running) {
        if (!$app.Path -or $app.Path -ne (Join-Path $env:BEDSIDE_ROON_DIR 'Roon.exe')) { exit 2 }
    }
    @{ networks=@(Get-BedsideInterfaces); roon=($running.Count -gt 0) } | ConvertTo-Json -Compress
    exit
}

if (!$Port -or !$ServerId -or !$PanelId -or !$Nic -or !$Profile -or !$Phone -or !$LocalIP -or
    $Phone.AddressFamily -ne 'InterNetwork' -or $LocalIP.AddressFamily -ne 'InterNetwork') { exit 1 }
$rule = "Bedside-Phone-Session-$ServerId"
if ($Mode -eq 'Request') {
    # Only this short, restricted firewall helper needs administrator consent.
    $signal = [Threading.EventWaitHandle]::new($false, 'ManualReset', "Local\$rule")
    try {
        $params = "-NoProfile -NonInteractive -WindowStyle Hidden -File `"$PSCommandPath`" -Mode Permit -Port $Port -ServerId $ServerId -PanelId $PanelId -Nic $Nic -Profile $Profile -LocalIP $LocalIP -Phone $Phone"
        $helper = Start-Process -FilePath "$PSHOME\powershell.exe" -ArgumentList $params -Verb RunAs -WindowStyle Hidden -PassThru
        while (!$helper.HasExited) {
            if ($signal.WaitOne(250)) {
                [Console]::WriteLine('active')
                $helper.WaitForExit()
                exit 0
            }
        }
        exit 1
    } catch { exit 2 }
    finally { $signal.Dispose() }
}

$panel = Get-Process -Id $PanelId
$node = Get-Process -Id $ServerId
if ($panel.ProcessName -notin 'pythonw','python' -or $node.ProcessName -ne 'node') { exit 1 }
$listener = Get-NetTCPConnection -LocalAddress $LocalIP.IPAddressToString -LocalPort $Port -State Listen
if ($listener.OwningProcess -ne $node.Id) { exit 1 }
$card = Get-BedsideInterfaces | Where-Object { $_.nic -eq $Nic -and $_.address -eq $LocalIP.IPAddressToString -and $_.profile -eq $Profile.ToString() }
if (!$card -or $Phone.Equals($LocalIP)) { exit 1 }
$mask = [uint32]::MaxValue -shl (32 - $card.prefix)
$a = [BitConverter]::ToUInt32([byte[]]($LocalIP.GetAddressBytes()[3..0]),0)
$b = [BitConverter]::ToUInt32([byte[]]($Phone.GetAddressBytes()[3..0]),0)
if ((($a -bxor $b) -band $mask) -ne 0) { exit 1 }
$signal = [Threading.EventWaitHandle]::OpenExisting("Local\$rule")
$created = $null
try {
    if ($panel.HasExited -or $node.HasExited) { exit 1 }
    $created = New-NetFirewallRule -Name $rule -DisplayName "Bedside Remote (temporary $ServerId)" `
        -Program $node.Path -Direction Inbound -Action Allow -Protocol TCP -LocalPort $Port `
        -LocalAddress $card.address -RemoteAddress $Phone.IPAddressToString -Profile Private `
        -InterfaceAlias $card.name -EdgeTraversalPolicy Block -Enabled True
    $signal.Set() | Out-Null
    while (!$panel.HasExited -and !$node.WaitForExit(1500)) {
        $net = Get-NetConnectionProfile -InterfaceIndex $Nic -ErrorAction SilentlyContinue
        if (!$net -or $net.NetworkCategory -ne 'Private' -or [guid]$net.InstanceID -ne $Profile) { break }
    }
} finally {
    if ($created) { Remove-NetFirewallRule -Name $rule }
    $signal.Dispose()
}
