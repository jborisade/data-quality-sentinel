$ErrorActionPreference = 'Stop'

$projectRoot = Split-Path -Parent $PSScriptRoot
$jsRoot = Join-Path $projectRoot 'src\main\resources\static\js'
$htmlRoot = Join-Path $projectRoot 'src\main\resources\static'

$node = Get-Command node -ErrorAction SilentlyContinue
if (-not $node) {
    throw 'Node.js was not found. Install Node.js, reopen PowerShell, and run this check again.'
}

$jsFiles = Get-ChildItem -Path $jsRoot -Filter '*.js' -File -Recurse
if ($jsFiles.Count -eq 0) {
    throw "No JavaScript files were found under $jsRoot"
}

foreach ($file in $jsFiles) {
    & node --check $file.FullName
    if ($LASTEXITCODE -ne 0) {
        throw "JavaScript syntax check failed: $($file.FullName)"
    }
}
Write-Host "PASS: JavaScript syntax ($($jsFiles.Count) files)" -ForegroundColor Green

$allJs = Get-ChildItem -Path $jsRoot -Filter '*.js' -File -Recurse
$directFetch = @($allJs | Where-Object { $_.Name -ne 'api.js' } | Select-String -Pattern '\bfetch\s*\(')
if ($directFetch.Count -gt 0) {
    $directFetch | ForEach-Object { Write-Host $_.ToString() }
    throw 'A page or helper calls fetch directly. Network requests must stay in js/api.js.'
}
Write-Host 'PASS: network calls are centralised in js/api.js' -ForegroundColor Green

$unsafePattern = '\b(innerHTML|outerHTML|insertAdjacentHTML|eval|document\.write)\b|\bnew\s+Function\s*\('
$unsafeMatches = @($allJs | Select-String -Pattern $unsafePattern)
if ($unsafeMatches.Count -gt 0) {
    $unsafeMatches | ForEach-Object { Write-Host $_.ToString() }
    throw 'Review unsafe DOM or dynamic-code APIs listed above.'
}
Write-Host 'PASS: no known unsafe DOM/dynamic-code APIs found' -ForegroundColor Green

$htmlFiles = Get-ChildItem -Path $htmlRoot -Filter '*.html' -File
$inlineHandlerPattern = '\son[a-z]+\s*='
$inlineStylePattern = '\sstyle\s*='
foreach ($file in $htmlFiles) {
    $content = Get-Content -Raw $file.FullName
    if ($content -match $inlineHandlerPattern) {
        throw "Inline event handler found in $($file.Name)"
    }
    if ($content -match $inlineStylePattern) {
        throw "Inline style attribute found in $($file.Name)"
    }
}
Write-Host "PASS: no inline event handlers or style attributes in $($htmlFiles.Count) HTML files" -ForegroundColor Green

Write-Host 'Frontend source checks completed. These checks do not replace a browser test or backend build.' -ForegroundColor Cyan
