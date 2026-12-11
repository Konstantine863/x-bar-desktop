param(
    [string]$BranchName = $env:GITHUB_HEAD_REF,
    [string]$TagName = $env:GITHUB_REF_NAME,
    [switch]$Tag
)

# CI/CD contract tests for the desktop repository.
# Run locally with: powershell -File scripts/ci/Test-CiWorkflow.ps1
# On a release tag:  ./scripts/ci/Test-CiWorkflow.ps1 -Tag

$ErrorActionPreference = "Stop"
$failures = New-Object System.Collections.Generic.List[string]

function Check([bool]$Condition, [string]$Message) {
    if (-not $Condition) {
        $failures.Add($Message)
    }
}

function Read-Utf8([string]$Path) {
    return [IO.File]::ReadAllText((Resolve-Path $Path), [Text.Encoding]::UTF8)
}

$version = (Select-String -Path build.gradle.kts -Pattern '^version = "(.+)"$').Matches[0].Groups[1].Value
$appVersion = (Select-String -Path src/main/kotlin/xbar/desktop/ui/AppVersion.kt -Pattern 'VERSION = "(.+)"').Matches[0].Groups[1].Value

Check ($version -match '^\d+\.\d+\.\d+$') "build.gradle.kts version '$version' is not semver"
Check ($version -eq $appVersion) "build.gradle.kts says $version but AppVersion.kt says $appVersion"

$notes = "docs/releases/v$version.md"
Check (Test-Path $notes) "Missing current release notes: $notes"
Check (-not (Test-Path "docs/releases/$version.md")) "Legacy notes path docs/releases/$version.md still exists"

$noteFiles = Get-ChildItem docs/releases -Filter 'v*.md' -File
Check ($noteFiles.Count -gt 0) "No v-prefixed release notes in docs/releases"

foreach ($file in $noteFiles) {
    $match = [regex]::Match($file.Name, '^v(\d+\.\d+\.\d+)\.md$')
    Check $match.Success "Release notes file is not named v<semver>.md: $($file.Name)"
    if (-not $match.Success) { continue }

    $expectedVersion = $match.Groups[1].Value
    $lines = [IO.File]::ReadAllLines($file.FullName, [Text.Encoding]::UTF8)

    Check ($lines.Length -gt 3) "$($file.Name) is too short to be bilingual"
    Check ($lines[0] -eq "## What's new in $expectedVersion") "$($file.Name) must start with: ## What's new in $expectedVersion"

    $separator = [Array]::IndexOf($lines, "---")
    Check ($separator -ge 1) "$($file.Name) must separate English and Russian with a --- line"
    Check ([Array]::LastIndexOf($lines, "---") -eq $separator) "$($file.Name) must contain exactly one --- separator"

    if ($separator -ge 1 -and $separator -lt $lines.Length - 1) {
        $after = $lines[($separator + 1)..($lines.Length - 1)]
        Check ([bool]($after | Where-Object { $_ -like '## *' })) "$($file.Name) has no Russian section heading after ---"
    } else {
        Check $false "$($file.Name) has no content after the --- separator"
    }
}

$ci = Read-Utf8 ".github/workflows/ci.yml"
foreach ($checkName in @("Build & unit tests", "Distributable smoke", "Release metadata")) {
    Check ($ci.Contains("name: $checkName")) "ci.yml does not declare the required check: $checkName"
}
Check ($ci.Contains("pull_request:")) "ci.yml must run on pull requests"
Check ($ci.Contains("branches: [ main ]")) "ci.yml must run on pushes to main"
Check ($ci.Contains("Test-CiWorkflow.ps1")) "ci.yml must run the CI workflow tests"

$release = Read-Utf8 ".github/workflows/release.yml"
Check ($release.Contains("tags: [ 'v*.*.*' ]")) "release.yml must run on v*.*.* tags"
Check ($release.Contains("body_path: release-body.md")) "release.yml must publish the notes file as the body"
Check ($release.Contains('name: ${{ env.VERSION }}')) "release.yml must publish a bare version title"
Check ($release.Contains('docs/releases/v')) "release.yml must read docs/releases/v<version>.md"
Check ($release.Contains("Test-CiWorkflow.ps1")) "release.yml must run the CI workflow tests"

if ($BranchName -match '^v\d+\.\d+\.\d+$') {
    Check ($BranchName -eq "v$version") "Release branch $BranchName must equal v$version"
}

if ($Tag) {
    Check ($TagName -eq "v$version") "Tag $TagName does not match version $version (expected v$version)"
}

if ($failures.Count -gt 0) {
    Write-Host "CI workflow tests failed:" -ForegroundColor Red
    foreach ($failure in $failures) {
        Write-Host " - $failure" -ForegroundColor Red
    }
    exit 1
}

Write-Host "CI workflow tests passed for version $version ($($noteFiles.Count) release notes files, 3 required checks)."
