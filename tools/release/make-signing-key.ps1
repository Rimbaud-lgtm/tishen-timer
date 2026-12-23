# 生成 替身计时 2 的签名密钥，并带你把它填进 GitHub。
# 只用 Windows 自带的功能，不用装任何东西。密钥只留在这台电脑上，脚本不会上传它。
#
#   powershell -ExecutionPolicy Bypass -File make-signing-key.ps1
#
# 可以重复运行：密钥已经有了就接着用，不会换新的。
param(
    [string]$Folder = (Join-Path $env:USERPROFILE 'tishen-timer-key'),
    [switch]$OnlyCreate
)
$ErrorActionPreference = 'Stop'

$keyFile = Join-Path $Folder 'tishen-timer.p12'
$passwordFile = Join-Path $Folder 'password.txt'
$haveKey = Test-Path -LiteralPath $keyFile
$havePassword = Test-Path -LiteralPath $passwordFile

if ($haveKey -and $havePassword) {
    Write-Host "密钥已经有了，接着用：$Folder"
    $password = [IO.File]::ReadAllText($passwordFile).Trim()
} elseif ($haveKey) {
    throw "$Folder 里有密钥，却没有 password.txt。请从备份里找回密码文件再运行。"
} else {
    New-Item -ItemType Directory -Force -Path $Folder | Out-Null

    $letters = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789'
    $bytes = New-Object byte[] 32
    $random = [Security.Cryptography.RandomNumberGenerator]::Create()
    $random.GetBytes($bytes)
    $random.Dispose()
    $password = -join ($bytes | ForEach-Object { $letters[$_ % $letters.Length] })
    [IO.File]::WriteAllText($passwordFile, $password)

    # 每个安装包里都会带着这个名字，所以不写任何个人信息。
    $cert = New-SelfSignedCertificate -Type Custom -Subject 'CN=tishen-timer' `
        -KeyAlgorithm RSA -KeyLength 3072 -HashAlgorithm SHA256 -KeyUsage DigitalSignature `
        -KeyExportPolicy Exportable -Provider 'Microsoft Software Key Storage Provider' `
        -CertStoreLocation 'Cert:\CurrentUser\My' -NotAfter (Get-Date).AddYears(40)
    try {
        $secure = ConvertTo-SecureString $password -AsPlainText -Force
        Export-PfxCertificate -Cert $cert -FilePath $keyFile -Password $secure | Out-Null
    } finally {
        # 系统证书库里不留副本，只留文件夹里的这一份。
        Remove-Item -LiteralPath ('Cert:\CurrentUser\My\' + $cert.Thumbprint) -DeleteKey
    }
    Write-Host "密钥做好了：$Folder"
}

if ($OnlyCreate) { return }

$page = 'https://github.com/Rimbaud-lgtm/tishen-timer/settings/secrets/actions/new'

function Add-Secret([string]$Step, [string]$Name, [string]$Value) {
    Set-Clipboard -Value $Value
    Start-Process $page
    Write-Host ''
    Write-Host "$Step 浏览器打开了 New secret 页面："
    Write-Host "   Name   填  $Name"
    Write-Host '   Secret 里按 Ctrl+V（内容已经复制好了）'
    Write-Host '   再点 Add secret'
    Read-Host '   加好以后，回到这里按回车' | Out-Null
}

Add-Secret '第 1 个，共 2 个。' 'ANDROID_SIGNING_KEY' ([Convert]::ToBase64String([IO.File]::ReadAllBytes($keyFile)))
Add-Secret '第 2 个，共 2 个。' 'ANDROID_SIGNING_PASSWORD' $password
Set-Clipboard -Value ' '

Write-Host ''
Write-Host '两个都加好了。最后请备份：把马上打开的这个文件夹整个复制到 U 盘或只有你能看的网盘。'
Write-Host '不要把里面的文件发给任何人，也不要放进仓库。'
Write-Host '丢了它，以后的新版就不能覆盖安装，用户都得先卸载。'
Start-Process explorer.exe $Folder
