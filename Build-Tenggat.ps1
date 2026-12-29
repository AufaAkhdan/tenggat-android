param(
    [Parameter(Mandatory)] [string] $JdkDirectory,
    [Parameter(Mandatory)] [string] $PlatformDirectory,
    [Parameter(Mandatory)] [string] $BuildToolsDirectory
)

$ErrorActionPreference = 'Stop'
$project = (Resolve-Path -LiteralPath $PSScriptRoot).Path
$jdk = (Resolve-Path -LiteralPath $JdkDirectory).Path
$platform = (Resolve-Path -LiteralPath $PlatformDirectory).Path
$tools = (Resolve-Path -LiteralPath $BuildToolsDirectory).Path
$build = Join-Path $project 'build'
$manifest = Join-Path $project 'AndroidManifest.xml'
$androidJar = Join-Path $platform 'android.jar'
$java = Join-Path $jdk 'bin/java.exe'
$javac = Join-Path $jdk 'bin/javac.exe'
$jar = Join-Path $jdk 'bin/jar.exe'
$keytool = Join-Path $jdk 'bin/keytool.exe'
$aapt = Join-Path $tools 'aapt2.exe'
$zipalign = Join-Path $tools 'zipalign.exe'
$d8 = Join-Path $tools 'lib/d8.jar'
$signer = Join-Path $tools 'lib/apksigner.jar'

foreach ($file in @($androidJar, $java, $javac, $jar, $keytool, $aapt, $zipalign, $d8, $signer)) {
    if (-not (Test-Path -LiteralPath $file -PathType Leaf)) {
        throw "Alat build tidak ditemukan: $file"
    }
}

function Invoke-BuildTool {
    param([string] $Executable, [string[]] $Arguments)
    & $Executable @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "Build gagal pada $Executable (kode $LASTEXITCODE)."
    }
}

New-Item -ItemType Directory -Path $build -Force | Out-Null
$build = (Resolve-Path -LiteralPath $build).Path
$work = Join-Path $build ("work-" + [Guid]::NewGuid().ToString("N"))
$classes = Join-Path $work 'classes'
$dex = Join-Path $work 'dex'
$generated = Join-Path $work 'generated'
New-Item -ItemType Directory -Path $classes, $dex, $generated | Out-Null

try {
    $resources = Join-Path $work 'resources.zip'
    $unsigned = Join-Path $work 'unsigned.apk'
    $aligned = Join-Path $work 'aligned.apk'
    $signed = Join-Path $work 'Tenggat.apk'
    $classJar = Join-Path $work 'classes.jar'
    $keystore = Join-Path $build 'tenggat-development.p12'

    Invoke-BuildTool $aapt @('compile', '--dir', (Join-Path $project 'res'), '-o', $resources)
    Invoke-BuildTool $aapt @('link', '-I', $androidJar, '--manifest', $manifest,
        '--java', $generated, '-o', $unsigned, $resources)

    $sources = @(Get-ChildItem -LiteralPath (Join-Path $project 'src'), $generated -Filter '*.java' -Recurse |
        ForEach-Object FullName)
    Invoke-BuildTool $javac (@('--release', '8', '-encoding', 'UTF-8', '-classpath', $androidJar,
        '-d', $classes) + $sources)
    Invoke-BuildTool $jar @('--create', '--file', $classJar, '-C', $classes, '.')
    Invoke-BuildTool $java @('-cp', $d8, 'com.android.tools.r8.D8', '--min-api', '26',
        '--lib', $androidJar, '--output', $dex, $classJar)
    Invoke-BuildTool $jar @('--update', '--file', $unsigned, '-C', $dex, 'classes.dex')
    Invoke-BuildTool $zipalign @('-P', '16', '-f', '4', $unsigned, $aligned)

    if (-not (Test-Path -LiteralPath $keystore -PathType Leaf)) {
        Invoke-BuildTool $keytool @('-genkeypair', '-keystore', $keystore, '-storetype', 'PKCS12',
            '-storepass', 'android', '-alias', 'tenggat-development', '-dname', 'CN=Tenggat Development',
            '-keyalg', 'RSA', '-keysize', '2048', '-validity', '10000')
    }
    Invoke-BuildTool $java @('-jar', $signer, 'sign', '--ks', $keystore, '--ks-pass', 'pass:android',
        '--ks-key-alias', 'tenggat-development', '--out', $signed, $aligned)
    Invoke-BuildTool $java @('-jar', $signer, 'verify', '--verbose', $signed)
    Copy-Item -LiteralPath $signed -Destination (Join-Path $build 'Tenggat.apk') -Force
    Get-Item -LiteralPath (Join-Path $build 'Tenggat.apk')
} finally {
    $resolvedWork = (Resolve-Path -LiteralPath $work).Path
    if ((Split-Path -Parent $resolvedWork) -eq $build -and (Split-Path -Leaf $resolvedWork) -like 'work-*') {
        Remove-Item -LiteralPath $resolvedWork -Recurse -Force
    }
}
