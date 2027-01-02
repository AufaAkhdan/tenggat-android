param(
    [Parameter(Mandatory)] [string] $JdkDirectory,
    [Parameter(Mandatory)] [string] $PlatformDirectory,
    [Parameter(Mandatory)] [string] $BuildToolsDirectory,
    [Parameter(Mandatory)] [string] $AndroidAllJar
)

$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$output = Join-Path $project 'build/regression'
$generated = Join-Path $output 'generated'
$classes = Join-Path $output 'classes'
$androidJar = Join-Path $PlatformDirectory 'android.jar'
$aapt = Join-Path $BuildToolsDirectory 'aapt2.exe'
New-Item -ItemType Directory -Path $classes, $generated -Force | Out-Null

& $aapt compile --dir "$project/res" -o "$output/resources.zip"
if ($LASTEXITCODE) { throw 'Resource compilation failed.' }
& $aapt link -I $androidJar --manifest "$project/AndroidManifest.xml" --java $generated -o "$output/test.apk" "$output/resources.zip"
if ($LASTEXITCODE) { throw 'Resource linking failed.' }

$sources = @(Get-ChildItem -LiteralPath "$project/src", $generated -Filter '*.java' -Recurse | ForEach-Object FullName)
& "$JdkDirectory/bin/javac.exe" --release 8 -encoding UTF-8 -classpath $androidJar -d $classes @sources "$PSScriptRoot/RegressionSmoke.java"
if ($LASTEXITCODE) { throw 'Test compilation failed.' }

# Use the JVM implementations of Android JSON and value classes ahead of the SDK stubs.
& "$JdkDirectory/bin/java.exe" -cp "$classes;$AndroidAllJar;$androidJar" id.tenggat.kuliah.RegressionSmoke
if ($LASTEXITCODE) { throw 'Regression tests failed.' }
