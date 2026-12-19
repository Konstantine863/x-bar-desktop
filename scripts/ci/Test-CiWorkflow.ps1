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

# The five required status checks. Names must match the job names exactly:
# the same contexts are configured in branch protection.
$requiredChecks = @(
    "Build & unit tests",
    "Build & unit tests (Linux)",
    "Distributable smoke",
    "Distributable smoke (Linux)",
    "Release metadata"
)

$ci = Read-Utf8 ".github/workflows/ci.yml"
foreach ($checkName in $requiredChecks) {
    # Имя job'а целиком: "name: Build & unit tests" не должно совпадать с "... (Linux)".
    $pattern = "(?m)^    name: " + [regex]::Escape($checkName) + "[ \t\r]*$"
    Check ([regex]::IsMatch($ci, $pattern)) "ci.yml does not declare the required check: $checkName"
}
Check ($ci.Contains("pull_request:")) "ci.yml must run on pull requests"
Check ($ci.Contains("branches: [ main ]")) "ci.yml must run on pushes to main"
Check ($ci.Contains("Test-CiWorkflow.ps1")) "ci.yml must run the CI workflow tests"
Check ($ci.Contains("runs-on: ubuntu-22.04")) "ci.yml must run the Linux jobs on ubuntu-22.04"
Check ($ci.Contains("xvfb-run -a ./gradlew test")) "ci.yml must run Linux unit tests under Xvfb"
Check ($ci.Contains("chmod +x gradlew")) "ci.yml must make gradlew executable on Linux (git tracks it as 100644)"
Check ($ci.Contains("createDistributable packageDeb linuxPortable")) "ci.yml must build the Linux app image, deb and portable tar"
Check ($ci.Contains("dpkg-deb -c")) "ci.yml must inspect the deb contents with dpkg-deb -c"
Check ($ci.Contains("tar -tzf")) "ci.yml must inspect the portable tar contents with tar -tzf"
Check ($ci.Contains("sudo apt-get install -y")) "ci.yml must install the deb before its smoke test"
Check ($ci.Contains("--smoke-test")) "ci.yml must smoke test the packaged applications"
Check ($ci.Contains("actions/upload-artifact@v4")) "ci.yml must upload test reports/artifacts"
Check ($ci.Contains("if: failure()")) "ci.yml must upload test reports only when a job fails"

$release = Read-Utf8 ".github/workflows/release.yml"
Check ($release.Contains("tags: [ 'v*.*.*' ]")) "release.yml must run on v*.*.* tags"
Check ($release.Contains("name: Windows packages")) "release.yml must declare the windows job"
Check ($release.Contains("name: Linux packages")) "release.yml must declare the linux job"
Check ($release.Contains("name: Publish release")) "release.yml must declare the publish job"
Check ($release.Contains("needs: [windows, linux]")) "release.yml must publish only after both platform jobs succeed"
Check ($release.Contains("contents: write")) "release.yml publish job must have contents: write"
Check ($release.Contains("cancel-in-progress: false")) "release.yml must not cancel an in-progress release"
Check (-not $release.Contains("cancel-in-progress: true")) "release.yml must not cancel an in-progress release"
Check ($release.Contains("runs-on: ubuntu-22.04")) "release.yml must build Linux packages on ubuntu-22.04"
Check ($release.Contains("chmod +x gradlew")) "release.yml must make gradlew executable on Linux (git tracks it as 100644)"
Check ($release.Contains("softprops/action-gh-release@v2")) "release.yml must publish with softprops/action-gh-release@v2"
Check ($release.Contains("body_path: release-body.md")) "release.yml must publish the notes file as the body"
Check ($release.Contains('name: ${{ env.VERSION }}')) "release.yml must publish a bare version title"
Check ($release.Contains('docs/releases/v')) "release.yml must read docs/releases/v<version>.md"
Check ($release.Contains("Test-CiWorkflow.ps1")) "release.yml must run the CI workflow tests"
Check ($release.Contains("SHA256SUMS.txt")) "release.yml must publish SHA256SUMS.txt"
Check ($release.Contains("sha256sum --check")) "release.yml must verify the generated SHA256SUMS.txt"
Check ($release.Contains("unzip -l")) "release.yml must inspect the Windows zip with unzip -l"
Check ($release.Contains("dpkg-deb -c")) "release.yml must inspect the deb with dpkg-deb -c"
Check ($release.Contains("tar -tzf")) "release.yml must inspect the Linux tar.gz with tar -tzf"
Check ($release.Contains("X-BAR-windows-setup.msi")) "release.yml must publish the stable-name Windows installer"

$readme = Read-Utf8 "README.md"
foreach ($checkName in $requiredChecks) {
    Check ($readme.Contains($checkName)) "README.md must document the required check: $checkName"
}
Check ($readme.Contains("ubuntu-22.04")) "README.md must name the Linux CI runner"
Check ($readme.Contains("/opt/x-bar")) "README.md must document the deb installation prefix /opt/x-bar"
Check ($readme.Contains("~/.config/X-BAR")) "README.md must document the Linux profile directory"
Check ($readme.Contains("cap_net_admin,cap_net_raw")) "README.md must document Linux TUN capabilities"
Check ($readme.Contains("SHA256SUMS.txt")) "README.md must document the shared checksum file"
Check (-not $readme.Contains("только Windows")) "README.md must not claim Windows-only support"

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

Write-Host "CI workflow tests passed for version $version ($($noteFiles.Count) release notes files, $($requiredChecks.Count) required checks)."
