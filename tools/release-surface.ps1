param(
    [string]$RepoRoot = (Join-Path $PSScriptRoot ".."),
    [string]$BuiltManifestRelativePath
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

<#
KnitTools release-surface -sopimus

Tama vahti tarkistaa vain KnitToolsissa tarkoituksella paatettyja release- ja arkkitehtuurirajoja.
Vahti vertaa ymparistosta ja debug.credentials.properties-tiedostosta luettuja tunnettuja tunnuksia tulostamatta niiden arvoja.

Odotetut sopimusarvot, varmistettu nykyisista lahdetiedostoista:
- Manifest permissions: android.permission.INTERNET, android.permission.VIBRATE.
- android.permission.RECORD_AUDIO on kielletty, koska voice/microphone-ominaisuudet on poistettu tuote-/turvapaattoksella.
- Application flags: usesCleartextTraffic=false, allowBackup=false, dataExtractionRules=@xml/data_extraction_rules,
  fullBackupContent=@xml/backup_rules, localeConfig=@xml/locales_config.
- Exported surface:
  activity .MainActivity exported=true
  receiver .widget.CounterWidgetReceiver exported=true
  receiver .widget.CounterWidgetActions exported=false
  provider androidx.core.content.FileProvider exported=false
- FileProvider rootit: files-path progress_photos -> progress_photos/, files-path pattern_captures -> pattern_captures/ ja cache-path shared_pattern_pdfs -> shared_pattern_pdfs/.
  yarn_photos, pattern_pdfs, broad files/cache/external roots ja external storage roots eivat kuulu jaettuun pintaan.
- Release signing gate riippuu KNITTOOLS_* signing -ymparistomuuttujista.
- Google Services -konfiguraatio on sallittu vain Firebase Crashlyticsia varten; Firebase Auth/Functions eivat kuulu Androidiin.
  Crashlytics alustetaan vain tallennetulla luvalla. Release-koonnin R8-mapping on erillinen.
  app/google-services.json saa olla paikallinen ignoroitu tiedosto, ja debug-build voi luoda
  app/src/debug/google-services.json -placeholderin, mutta kumpikaan ei saa olla git-indexissa.
- debug.credentials.properties on paikallinen, ignoroitu ja git-indexin ulkopuolella.
- Sentry saa olla vain debugImplementation + app/src/debug; app/src/release on no-op eika release/main lahdekoodi saa importata io.sentrya.
- Firebase AI, ML Kit, Gemini/Google Generative AI ja voice/speech dependencyt eivat kuulu projektiin.
- Tunnettuja paikallisista tai ymparistomuuttujista luettuja Ravelry secret -arvoja ei saa esiintya lahteissa,
  resursseissa, BuildConfig/generoiduissa vakioissa, Gradle-tiedostoissa, manifesteissa, testeissa, APK:ssa tai AAB:ssa.
- Room-version luetaan @Database-annotaatiosta. Schema exportin pitaa olla paalla, N.json pitaa loytya,
  ja auto/manual-migraatiopolun pitaa ulottua varhaisimmasta exportoidusta schemasta versioon N.
- Widget counter launch on CounterLaunchTokenStore-tokenilla rajattu, eikä poistettua Ravelry-OAuth-callbackia saa palauttaa.
- locales_config.xml ja app/src/main/res/values* kielihakemistot ovat pariteetissa; default values vastaa localea en.
#>

$RepoRoot = (Resolve-Path -LiteralPath $RepoRoot).Path
if ($RepoRoot.Length -gt [IO.Path]::GetPathRoot($RepoRoot).Length) {
    $RepoRoot = $RepoRoot.TrimEnd([IO.Path]::DirectorySeparatorChar, [IO.Path]::AltDirectorySeparatorChar)
}
if ($BuiltManifestRelativePath -and
    ([IO.Path]::IsPathRooted($BuiltManifestRelativePath) -or
        -not (Test-Path -LiteralPath (Join-Path $RepoRoot $BuiltManifestRelativePath) -PathType Leaf))) {
    throw 'BuiltManifestRelativePath must identify the manifest from the release build under review.'
}
$AndroidNamespace = "http://schemas.android.com/apk/res/android"
$Results = New-Object System.Collections.Generic.List[object]

function Join-RepoPath {
    param([string]$RelativePath)
    return (Join-Path $RepoRoot $RelativePath)
}

function Read-TextFile {
    param([string]$RelativePath)
    $path = Join-RepoPath $RelativePath
    if (-not (Test-Path -LiteralPath $path)) {
        throw "Missing file: $RelativePath"
    }
    return (Get-Content -Raw -LiteralPath $path)
}

function Read-XmlFile {
    param([string]$RelativePath)
    [xml](Read-TextFile $RelativePath)
}

function Get-AndroidAttribute {
    param(
        [System.Xml.XmlNode]$Node,
        [string]$Name
    )

    if ($null -eq $Node) {
        return $null
    }

    $value = $Node.GetAttribute($Name, $AndroidNamespace)
    if ([string]::IsNullOrEmpty($value)) {
        return $null
    }

    return $value
}

function Get-LineNumber {
    param(
        [string]$RelativePath,
        [string]$Pattern
    )

    $path = Join-RepoPath $RelativePath
    if (-not (Test-Path -LiteralPath $path)) {
        return $null
    }

    $lines = @(Get-Content -LiteralPath $path)
    for ($index = 0; $index -lt $lines.Count; $index++) {
        if ($lines[$index] -match $Pattern) {
            return ($index + 1)
        }
    }

    return $null
}

function Add-CheckResult {
    param(
        [ValidateSet("PASS", "WARN", "FAIL")]
        [string]$Status,
        [string]$Check,
        [string]$Message,
        [string]$RelativePath = "",
        [Nullable[int]]$Line = $null
    )

    $Message = Remove-SecretValuesFromDiagnostic -Text $Message -Secrets $script:KnownRavelrySecrets
    $RelativePath = Remove-SecretValuesFromDiagnostic -Text $RelativePath -Secrets $script:KnownRavelrySecrets
    $lineText = "[$Status] $Check`: $Message"
    if ($Status -ne "PASS" -and -not [string]::IsNullOrWhiteSpace($RelativePath)) {
        $lineText += " in $RelativePath"
        if ($null -ne $Line) {
            $lineText += " (line $Line)"
        }
    }

    Write-Output $lineText
    $Results.Add(
        [pscustomobject]@{
            Status = $Status
            Check = $Check
            Message = $Message
            Path = $RelativePath
            Line = $Line
        }
    ) | Out-Null
}

function Add-Pass {
    param([string]$Check, [string]$Message)
    Add-CheckResult -Status "PASS" -Check $Check -Message $Message
}

function Add-Warn {
    param([string]$Check, [string]$Message, [string]$RelativePath = "", [Nullable[int]]$Line = $null)
    Add-CheckResult -Status "WARN" -Check $Check -Message $Message -RelativePath $RelativePath -Line $Line
}

function Add-Fail {
    param([string]$Check, [string]$Message, [string]$RelativePath = "", [Nullable[int]]$Line = $null)
    Add-CheckResult -Status "FAIL" -Check $Check -Message $Message -RelativePath $RelativePath -Line $Line
}

function Compare-SetValues {
    param(
        [string[]]$Actual,
        [string[]]$Expected
    )

    $actualSorted = @($Actual | Sort-Object -CaseSensitive -Unique)
    $expectedSorted = @($Expected | Sort-Object -CaseSensitive -Unique)
    [pscustomobject]@{
        Missing = @($expectedSorted | Where-Object { $_ -cnotin $actualSorted })
        Extra = @($actualSorted | Where-Object { $_ -cnotin $expectedSorted })
        Matches = (@(Compare-Object -CaseSensitive -ReferenceObject $expectedSorted -DifferenceObject $actualSorted).Count -eq 0)
    }
}

function Get-CodeLines {
    param([string]$RelativePath)

    $path = Join-RepoPath $RelativePath
    if (-not (Test-Path -LiteralPath $path)) {
        return @()
    }

    $rawLines = @(Get-Content -LiteralPath $path)
    $rawText = $rawLines -join "`n"
    $lexemes = [regex]@'
(?sx)""".*?"""|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|/\*|//[^\r\n]*|\#[^\r\n]*
'@
    $blockMarkers = [regex]'/\*|\*/'
    $codeText = [Text.StringBuilder]::new($rawText)
    $offset = 0
    while ($offset -lt $rawText.Length) {
        $token = $lexemes.Match($rawText, $offset)
        if (!$token.Success) { break }
        $offset = $token.Index + $token.Length
        if ($token.Value -eq '/*') {
            $depth = 1
            while ($depth -gt 0 -and $offset -lt $rawText.Length) {
                $marker = $blockMarkers.Match($rawText, $offset)
                if (!$marker.Success) {
                    $offset = $rawText.Length
                    break
                }
                $offset = $marker.Index + $marker.Length
                if ($marker.Value -eq '/*') { $depth++ } else { $depth-- }
            }
        } elseif (!$token.Value.StartsWith('//') -and !$token.Value.StartsWith('#')) {
            continue
        }
        $length = $offset - $token.Index
        $masked = $rawText.Substring($token.Index, $length) -replace '[^\r\n]', ' '
        [void]$codeText.Remove($token.Index, $length).Insert($token.Index, $masked)
    }
    $codeLines = $codeText.ToString() -split "`n"
    $result = @()
    for ($index = 0; $index -lt $rawLines.Count; $index++) {
        $result += [pscustomobject]@{
            Number = $index + 1
            Text = $codeLines[$index]
            Raw = $rawLines[$index]
        }
    }

    return $result
}

function Get-RelativeFiles {
    param(
        [string]$RelativeDirectory,
        [string]$Filter = "*"
    )

    $directory = Join-RepoPath $RelativeDirectory
    if (-not (Test-Path -LiteralPath $directory)) {
        return @()
    }

    return @(
        Get-ChildItem -LiteralPath $directory -Recurse -File -Filter $Filter |
            ForEach-Object {
                $_.FullName.Substring($RepoRoot.Length + 1).Replace("\", "/")
            }
    )
}

function Get-RelativeFilesForRoots {
    param([string[]]$RelativeRoots)

    $files = @()
    foreach ($relativeRoot in $RelativeRoots) {
        $path = Join-RepoPath $relativeRoot
        if (-not (Test-Path -LiteralPath $path)) {
            continue
        }

        if ((Get-Item -LiteralPath $path).PSIsContainer) {
            $files += @(
                Get-ChildItem -LiteralPath $path -Recurse -File -Force |
                    ForEach-Object {
                        $_.FullName.Substring($RepoRoot.Length + 1).Replace("\", "/")
                    }
            )
        } else {
            $files += $relativeRoot.Replace("\", "/")
        }
    }

    return @($files | Sort-Object -CaseSensitive -Unique)
}

function Invoke-Git {
    param([string[]]$Arguments)

    $previousErrorActionPreference = $ErrorActionPreference
    $savedEnvironment = @{}
    try {
        # Windows PowerShell 5.1 muuntaa natiiviprosessin stderr-rivit virhetietueiksi.
        # Exit-koodi on tämän sopimuksen lähdetotuus, joten kerää tulos ilman terminating erroria.
        $ErrorActionPreference = "Continue"
        foreach ($name in $script:GitLocalVariableNames) {
            $value = [Environment]::GetEnvironmentVariable($name, "Process")
            if ($null -ne $value) {
                $savedEnvironment[$name] = $value
                [Environment]::SetEnvironmentVariable($name, $null, "Process")
            }
        }
        $output = & git -C $RepoRoot @Arguments 2>$null
        $exitCode = $LASTEXITCODE
    } finally {
        foreach ($name in $savedEnvironment.Keys) {
            [Environment]::SetEnvironmentVariable($name, $savedEnvironment[$name], "Process")
        }
        $ErrorActionPreference = $previousErrorActionPreference
    }
    [pscustomobject]@{
        ExitCode = $exitCode
        Output = @($output)
    }
}

function Test-RepositoryIgnoreRule {
    param([string]$RelativePath)

    $ignore = Invoke-Git -Arguments @("check-ignore", "--no-index", "-v", "--", $RelativePath)
    if ($ignore.ExitCode -ne 0 -or $ignore.Output.Count -ne 1) { return $false }
    if ($ignore.Output[0] -notmatch '^(?<file>(?:[^:\t]+/)?\.gitignore):\d+:[^!\t][^\t]*\t') {
        return $false
    }

    $tracked = Invoke-Git -Arguments @("ls-files", "--error-unmatch", "--", $Matches.file)
    return $tracked.ExitCode -eq 0
}

function Test-ManifestPermissions {
    $check = "permissions"
    $relativePath = "app/src/main/AndroidManifest.xml"

    try {
        $xml = Read-XmlFile $relativePath
        $expected = @(
            "android.permission.INTERNET",
            "android.permission.VIBRATE"
        )
        $permissionNodes = @()
        foreach ($node in $xml.DocumentElement.SelectNodes("uses-permission|uses-permission-sdk-23|uses-permission-sdk-m")) {
            $permission = Get-AndroidAttribute -Node $node -Name "name"
            $operation = $node.GetAttribute("node", "http://schemas.android.com/tools")
            if ($operation -eq "removeAll" -or ($operation -eq "remove" -and $permission -cin $expected)) {
                Add-Fail -Check $check -Message "main manifest removes required permissions" -RelativePath $relativePath
                return
            }
            if ($operation -ne "remove") { $permissionNodes += $node }
        }
        $actual = @(
            $permissionNodes |
                ForEach-Object { Get-AndroidAttribute -Node $_ -Name "name" } |
                Where-Object { -not [string]::IsNullOrWhiteSpace($_) }
        )
        $comparison = Compare-SetValues -Actual $actual -Expected $expected

        if ($comparison.Matches) {
            $unrestricted = @($permissionNodes |
                Where-Object { -not (Get-AndroidAttribute -Node $_ -Name "maxSdkVersion") } |
                ForEach-Object { Get-AndroidAttribute -Node $_ -Name "name" })
            if (@($expected | Where-Object { $_ -cnotin $unrestricted }).Count -gt 0) {
                Add-Fail -Check $check -Message "required app permissions must apply without an SDK cap" -RelativePath $relativePath
                return
            }
            $overlay = "app/src/release/AndroidManifest.xml"
            if (Test-Path -LiteralPath (Join-RepoPath $overlay)) {
                $overlayXml = Read-XmlFile $overlay
                foreach ($node in @($overlayXml.DocumentElement.SelectNodes("uses-permission|uses-permission-sdk-23|uses-permission-sdk-m"))) {
                    $permission = Get-AndroidAttribute -Node $node -Name "name"
                    $operation = $node.GetAttribute("node", "http://schemas.android.com/tools")
                    if ($operation -eq "removeAll" -or
                        ($operation -eq "remove" -and $permission -cin $expected) -or
                        ($operation -ne "remove" -and $permission -cin $expected -and (Get-AndroidAttribute -Node $node -Name "maxSdkVersion")) -or
                        ($operation -ne "remove" -and $permission -cnotin $expected)) {
                        Add-Fail -Check $check -Message "release source overlay changes the app permission contract: $permission" -RelativePath $overlay
                        return
                    }
                }
            }
            $built = Get-BuiltReleaseManifestPath
            if ($built) {
                $builtXml = Read-XmlFile $built
                $builtNodes = @($builtXml.DocumentElement.SelectNodes("uses-permission|uses-permission-sdk-23|uses-permission-sdk-m"))
                $builtPermissions = @($builtNodes | ForEach-Object { Get-AndroidAttribute -Node $_ -Name "name" })
                $builtUnrestricted = @($builtNodes |
                    Where-Object { -not (Get-AndroidAttribute -Node $_ -Name "maxSdkVersion") } |
                    ForEach-Object { Get-AndroidAttribute -Node $_ -Name "name" })
                $missing = @($expected | Where-Object { $_ -cnotin $builtUnrestricted })
                if ($missing.Count -gt 0 -or "android.permission.RECORD_AUDIO" -in $builtPermissions) {
                    Add-Fail -Check $check -Message "built release is missing an unrestricted required permission or declares forbidden RECORD_AUDIO" -RelativePath $built
                    return
                }
                Add-Pass -Check $check -Message "exact app source set and built release required/forbidden permissions match contract"
            } else {
                Add-Pass -Check $check -Message "exact app source set matches contract (built release manifest unavailable)"
            }
            return
        }

        $parts = @()
        if ("android.permission.RECORD_AUDIO" -in $actual) {
            $parts += "RECORD_AUDIO is forbidden because voice features were removed by product decision"
        }
        if ($comparison.Missing.Count -gt 0) {
            $parts += "missing: $($comparison.Missing -join ', ')"
        }
        if ($comparison.Extra.Count -gt 0) {
            $parts += "unexpected: $($comparison.Extra -join ', ')"
        }

        $line = Get-LineNumber -RelativePath $relativePath -Pattern "RECORD_AUDIO|uses-permission"
        Add-Fail -Check $check -Message ($parts -join "; ") -RelativePath $relativePath -Line $line
    } catch {
        Add-Fail -Check $check -Message $_.Exception.Message -RelativePath $relativePath
    }
}

function Test-ManifestFlags {
    $check = "manifest-flags"
    $relativePath = "app/src/main/AndroidManifest.xml"

    try {
        $expected = @(
            [pscustomobject]@{ Name = "usesCleartextTraffic"; Value = "false" },
            [pscustomobject]@{ Name = "allowBackup"; Value = "false" },
            [pscustomobject]@{ Name = "dataExtractionRules"; Value = "@xml/data_extraction_rules" },
            [pscustomobject]@{ Name = "fullBackupContent"; Value = "@xml/backup_rules" },
            [pscustomobject]@{ Name = "localeConfig"; Value = "@xml/locales_config" }
        )

        $problems = @()
        $firstLine = $null
        $overlay = "app/src/release/AndroidManifest.xml"
        $built = Get-BuiltReleaseManifestPath
        $paths = @($relativePath)
        if (Test-Path -LiteralPath (Join-RepoPath $overlay)) { $paths += $overlay }
        if ($built) { $paths += $built }
        foreach ($inputPath in $paths) {
            $xml = Read-XmlFile $inputPath
            $application = $xml.DocumentElement.SelectSingleNode("application")
            if ($inputPath -eq $overlay -and $null -eq $application) { continue }
            $toolsNamespace = "http://schemas.android.com/tools"
            foreach ($item in $expected) {
                $actual = Get-AndroidAttribute -Node $application -Name $item.Name
                if ($inputPath -eq $overlay) {
                    $removed = @($application.GetAttribute("remove", $toolsNamespace) -split '\s*,\s*')
                    foreach ($attribute in $removed) {
                        $parts = $attribute.Trim() -split ':', 2
                        if ($parts.Count -eq 2 -and $parts[1] -ceq $item.Name -and
                            $application.GetNamespaceOfPrefix($parts[0]) -ceq 'http://schemas.android.com/apk/res/android') {
                            $actual = "[removed]"
                        }
                    }
                    if (!$actual -and $application.GetAttribute("node", $toolsNamespace) -notin @("replace", "remove")) { continue }
                }
                if ($actual -ne $item.Value) {
                    $problems += "$($item.Name) expected '$($item.Value)' but was '$actual' in $inputPath"
                    if ($null -eq $firstLine) {
                        $relativePath = $inputPath
                        $firstLine = Get-LineNumber -RelativePath $inputPath -Pattern $item.Name
                    }
                }
            }
        }

        if ($problems.Count -eq 0) {
            $scope = if ($built) { "source and built release manifest" } else { "source manifests only; built release manifest unavailable" }
            Add-Pass -Check $check -Message "release and privacy attributes match contract ($scope)"
        } else {
            Add-Fail -Check $check -Message ($problems -join "; ") -RelativePath $relativePath -Line $firstLine
        }
    } catch {
        Add-Fail -Check $check -Message $_.Exception.Message -RelativePath $relativePath
    }
}

function Get-BuiltReleaseManifestPath {
    if ($BuiltManifestRelativePath) { $BuiltManifestRelativePath }
}

function Test-ExportedSurface {
    $check = "exported-components"
    $relativePath = "app/src/main/AndroidManifest.xml"

    try {
        $package = "com.finnvek.knittools"
        $expected = [hashtable]::new(@{
            "activity|${package}.MainActivity" = "true"
            "receiver|${package}.widget.CounterWidgetReceiver" = "true"
            "receiver|${package}.widget.CounterWidgetActions" = "false"
            "provider|androidx.core.content.FileProvider" = "false"
        }, [StringComparer]::Ordinal)
        $dependencyPermissions = [hashtable]::new(@{
            "service|androidx.glance.appwidget.GlanceRemoteViewsService" = "android.permission.BIND_REMOTEVIEWS"
            "service|androidx.work.impl.background.systemjob.SystemJobService" = "android.permission.BIND_JOB_SERVICE"
            "receiver|androidx.work.impl.diagnostics.DiagnosticsReceiver" = "android.permission.DUMP"
            "receiver|androidx.profileinstaller.ProfileInstallReceiver" = "android.permission.DUMP"
        }, [StringComparer]::Ordinal)

        $manifestInputs = @([pscustomobject]@{ Path = $relativePath; Overlay = $false; Built = $false })
        $overlay = "app/src/release/AndroidManifest.xml"
        if (Test-Path -LiteralPath (Join-RepoPath $overlay)) {
            $manifestInputs += [pscustomobject]@{ Path = $overlay; Overlay = $true; Built = $false }
        }
        $built = Get-BuiltReleaseManifestPath
        if ($built) {
            $manifestInputs += [pscustomobject]@{ Path = $built; Overlay = $false; Built = $true }
        }

        $problems = @()
        $firstPath = $null
        $firstLine = $null
        foreach ($inputManifest in $manifestInputs) {
            $relativePath = $inputManifest.Path
            $xml = Read-XmlFile $relativePath
            $components = [hashtable]::new([StringComparer]::Ordinal)
            $toolsNamespace = "http://schemas.android.com/tools"
            foreach ($node in @($xml.DocumentElement.SelectNodes(
                "application/activity|application/activity-alias|application/receiver|application/service|application/provider"
            ))) {
                $name = Get-AndroidAttribute -Node $node -Name "name"
                $exported = Get-AndroidAttribute -Node $node -Name "exported"
                $permission = Get-AndroidAttribute -Node $node -Name "permission"
                $nodeOperation = $node.GetAttribute("node", $toolsNamespace)
                $removedAttributes = @($node.GetAttribute("remove", $toolsNamespace) -split ',' | ForEach-Object { $_.Trim() -replace '^.*:', '' })
                if ($name -and $name.StartsWith(".")) {
                    $key = "$($node.LocalName)|$package$name"
                } elseif ($name -and !$name.Contains(".")) {
                    $key = "$($node.LocalName)|$package.$name"
                } else {
                    $key = "$($node.LocalName)|$name"
                }
                $components[$key] = $true
                $problem = $null
                if ($nodeOperation -eq "removeAll" -and @($expected.Keys -like "$($node.LocalName)|*").Count -gt 0) {
                    $problem = "removeAll removes required components of type '$($node.LocalName)'"
                } elseif ($expected.ContainsKey($key)) {
                    if ($nodeOperation -in @("remove", "removeAll")) {
                        $problem = "expected component '$key' is removed"
                    } elseif ('exported' -in $removedAttributes) {
                        $problem = "component '$key' explicitly removes the required exported attribute"
                    } elseif ((!$inputManifest.Overlay -or $exported -or $nodeOperation -eq "replace") -and
                        $exported -ne $expected[$key]) {
                        $problem = "component '$key' exported expected '$($expected[$key])' but was '$exported'"
                    }
                } elseif ($nodeOperation -notin @("remove", "removeAll") -and $exported -and $exported -ne "false" -and
                    !($inputManifest.Built -and $exported -eq "true" -and
                        $dependencyPermissions.ContainsKey($key) -and $permission -eq $dependencyPermissions[$key])) {
                    $problem = "unexpected exported component '$key'"
                }
                if ($problem) {
                    $problems += "$problem in $relativePath"
                    if (!$firstPath) {
                        $firstPath = $relativePath
                        if ($name) {
                            $firstLine = Get-LineNumber -RelativePath $relativePath -Pattern ([regex]::Escape($name))
                        }
                    }
                }
            }
            if (!$inputManifest.Overlay) {
                foreach ($key in $expected.Keys | Where-Object { !$components.ContainsKey($_) }) {
                    $problems += "expected component '$key' missing in $relativePath"
                    if (!$firstPath) { $firstPath = $relativePath }
                }
            }
        }

        if ($problems.Count -gt 0) {
            Add-Fail -Check $check -Message ($problems -join "; ") -RelativePath $firstPath -Line $firstLine
        } elseif ($built) {
            Add-Pass -Check $check -Message "exported components match contract in source and $built"
        } else {
            Add-Pass -Check $check -Message "main and release source manifest exported components match contract (built release manifest unavailable)"
        }
    } catch {
        Add-Fail -Check $check -Message $_.Exception.Message -RelativePath $relativePath
    }
}

function Test-FileProviderRoots {
    $check = "file-provider-roots"
    $manifestPath = "app/src/main/AndroidManifest.xml"
    $pathsPath = "app/src/main/res/xml/file_paths.xml"
    $releasePaths = "app/src/release/res/xml/file_paths.xml"

    try {
        if (Test-Path -LiteralPath (Join-RepoPath $releasePaths)) {
            $pathsPath = $releasePaths
        }
        $manifest = Read-XmlFile $manifestPath
        $toolsNamespace = 'http://schemas.android.com/tools'
        $application = $manifest.DocumentElement.SelectSingleNode("application")
        $provider = @($application.SelectNodes("provider")) |
            Where-Object { (Get-AndroidAttribute -Node $_ -Name "name") -eq "androidx.core.content.FileProvider" } |
            Select-Object -First 1

        $problems = @()
        $firstPath = $pathsPath
        $firstLine = $null
        if ($null -eq $provider) {
            $problems += "FileProvider declaration missing"
            $firstPath = $manifestPath
        } else {
            $metadata = @($provider.SelectNodes("meta-data")) |
                Where-Object { (Get-AndroidAttribute -Node $_ -Name "name") -eq "android.support.FILE_PROVIDER_PATHS" } |
                Select-Object -First 1
            if ((Get-AndroidAttribute $provider "grantUriPermissions") -cne "true") {
                $problems += "FileProvider must grant URI permissions in $manifestPath"
                $firstPath = $manifestPath
            }
            $resource = Get-AndroidAttribute -Node $metadata -Name "resource"
            $removed = @($provider.SelectNodes("meta-data") | Where-Object {
                $_.GetAttribute('node', $toolsNamespace) -eq 'removeAll' -or
                    ((Get-AndroidAttribute $_ 'name') -eq 'android.support.FILE_PROVIDER_PATHS' -and
                        ($_.GetAttribute('node', $toolsNamespace) -eq 'remove' -or
                            $_.GetAttribute('remove', $toolsNamespace) -match '(?:^|,)\s*(?:\w+:)?resource\s*(?:,|$)'))
            })
            if ($resource -ne "@xml/file_paths" -or $removed.Count -gt 0) {
                $problems += "FileProvider metadata expected '@xml/file_paths' but was '$resource'"
                $firstPath = $manifestPath
                $firstLine = Get-LineNumber -RelativePath $manifestPath -Pattern "FILE_PROVIDER_PATHS|file_paths"
            }
        }

        $releaseManifest = 'app/src/release/AndroidManifest.xml'
        $builtManifest = Get-BuiltReleaseManifestPath
        $toolsNamespace = 'http://schemas.android.com/tools'
        foreach ($candidate in @($releaseManifest, $builtManifest) | Where-Object { $_ -and (Test-Path -LiteralPath (Join-RepoPath $_)) }) {
            $release = Read-XmlFile $candidate
            $releaseProvider = @($release.DocumentElement.SelectNodes('application/provider')) |
                Where-Object { (Get-AndroidAttribute -Node $_ -Name 'name') -eq 'androidx.core.content.FileProvider' } |
                Select-Object -First 1
            if ($null -eq $releaseProvider) {
                if ($candidate -eq $builtManifest) {
                    $problems += "FileProvider is missing in $candidate"
                    $firstPath = $candidate
                }
                continue
            }
            $releaseMetadata = @($releaseProvider.SelectNodes('meta-data')) |
                Where-Object { (Get-AndroidAttribute -Node $_ -Name 'name') -eq 'android.support.FILE_PROVIDER_PATHS' } |
                Select-Object -First 1
            $releaseResource = Get-AndroidAttribute -Node $releaseMetadata -Name 'resource'
            $isMerged = $candidate -eq $builtManifest
            $providerReplacement = $releaseProvider.GetAttribute('node', $toolsNamespace) -in @('remove', 'removeAll', 'replace')
            $grant = Get-AndroidAttribute $releaseProvider 'grantUriPermissions'
            if (($isMerged -or $providerReplacement -or $grant) -and $grant -cne 'true' -or
                $releaseProvider.GetAttribute('remove', $toolsNamespace) -match '(?:^|,)\s*\w+:grantUriPermissions\s*(?:,|$)') {
                $problems += "FileProvider must grant URI permissions in $candidate"
                $firstPath = $candidate
            }
            $metadataRemoval = @($releaseProvider.SelectNodes('meta-data')) | Where-Object {
                $_.GetAttribute('node', $toolsNamespace) -eq 'removeAll' -or
                    ((Get-AndroidAttribute $_ 'name') -eq 'android.support.FILE_PROVIDER_PATHS' -and
                        ($_.GetAttribute('node', $toolsNamespace) -eq 'remove' -or
                        @(($_.GetAttribute('remove', $toolsNamespace) -split ',') -match '\bresource\s*$').Count -gt 0))
            }
            $metadataReplacement = $null -ne $releaseMetadata -and $releaseMetadata.GetAttribute('node', $toolsNamespace) -eq 'replace'
            $providerDropsChildren = $releaseProvider.GetAttribute('node', $toolsNamespace) -eq 'mergeOnlyAttributes'
            if ($metadataRemoval -or (($isMerged -or $providerReplacement -or $providerDropsChildren -or $metadataReplacement -or $releaseResource) -and
                $releaseResource -ne '@xml/file_paths')) {
                $problems += "FileProvider metadata in $candidate must preserve '@xml/file_paths'"
                $firstPath = $candidate
                $firstLine = Get-LineNumber -RelativePath $candidate -Pattern 'FILE_PROVIDER_PATHS|FileProvider'
            }
        }

        $variants = @{ xml = $pathsPath }
        foreach ($sourceSet in @("main", "release")) {
            foreach ($resource in Get-RelativeFiles "app/src/$sourceSet/res" "file_paths.xml") {
                if ($resource -cmatch '/res/(xml(?:-[^/]+)?)/file_paths\.xml$') {
                    $variants[$Matches[1]] = $resource
                }
            }
        }
        foreach ($resourcePath in $variants.Values) {
            $countBefore = $problems.Count
            $xml = Read-XmlFile $resourcePath
            $expected = @{
                "files-path|progress_photos|progress_photos/" = $true
                "files-path|pattern_captures|pattern_captures/" = $true
                "cache-path|shared_pattern_pdfs|shared_pattern_pdfs/" = $true
            }
            $actual = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
            foreach ($node in @($xml.DocumentElement.ChildNodes | Where-Object { $_.NodeType -eq [System.Xml.XmlNodeType]::Element })) {
                $key = "$($node.LocalName)|$($node.GetAttribute("name"))|$($node.GetAttribute("path"))"
                [void]$actual.Add($key)

                $name = $node.GetAttribute("name")
                $path = $node.GetAttribute("path")
                if ($node.LocalName -in @("root-path", "external-path", "external-files-path", "external-cache-path")) {
                    $problems += "broad root '$($node.LocalName)' is not allowed"
                }
                if ($path -in @("", ".", "./", "/", "../")) {
                    $problems += "broad path '$path' is not allowed for root '$name'"
                }
                if ($key -cnotin $expected.Keys) {
                    $problems += "unexpected root '$name' path '$path'"
                    if ($countBefore -eq 0 -and $null -eq $firstLine) {
                        $firstLine = Get-LineNumber -RelativePath $resourcePath -Pattern ([regex]::Escape($name))
                    }
                }
            }

            foreach ($key in $expected.Keys) {
                if (-not $actual.Contains($key)) {
                    $problems += "missing expected root '$key'"
                }
            }
            if ($countBefore -eq 0 -and $problems.Count -gt 0) { $firstPath = $resourcePath }
        }

        if ($problems.Count -eq 0) {
            Add-Pass -Check $check -Message "FileProvider roots match contract"
        } else {
            Add-Fail -Check $check -Message ($problems -join "; ") -RelativePath $firstPath -Line $firstLine
        }
    } catch {
        Add-Fail -Check $check -Message $_.Exception.Message -RelativePath $pathsPath
    }
}

function Test-ReleaseGates {
    $check = "release-gates"
    $relativePath = "app/build.gradle.kts"

    try {
        $text = (Get-CodeLines $relativePath | ForEach-Object { $_.Text }) -join "`n"
        $requiredAnchors = @(
            "releaseSigningEnvNames",
            "releaseSigningAvailable",
            "requiredReleaseEnv",
            "signingConfigs",
            "appReleaseArtifactTasks",
            "missingSigningEnvNames",
            "Release build estetty",
            "GoogleServicesJsonTaskActions.verify",
            "verifyGoogleServicesJson",
            "firebaseConfiguredArtifactTaskNames",
            "KNITTOOLS_GOOGLE_SERVICES_JSON_BASE64"
        )

        $legacyRavelryAnchors = @(@(
            "releaseRavelryEnvNames",
            "embeddedRavelryCredentialsAllowed",
            "KNITTOOLS_ALLOW_EMBEDDED_RAVELRY_SECRETS",
            "KNITTOOLS_RAVELRY_BASIC_AUTH_USER",
            "KNITTOOLS_RAVELRY_BASIC_AUTH_PASSWORD",
            "KNITTOOLS_RAVELRY_OAUTH2_CLIENT_ID",
            "KNITTOOLS_RAVELRY_OAUTH2_CLIENT_SECRET"
        ) | Where-Object { $text.Contains($_) })

        $missing = @($requiredAnchors | Where-Object { -not $text.Contains($_) })
        if ($missing.Count -eq 0 -and $legacyRavelryAnchors.Count -eq 0) {
            Add-Pass -Check $check -Message "release signing and Firebase config anchors are present (static drift check)"
        } else {
            $parts = @()
            if ($missing.Count -gt 0) {
                $parts += "missing gate anchors: $($missing -join ', ')"
            }
            if ($legacyRavelryAnchors.Count -gt 0) {
                $parts += "legacy Android Ravelry credential gate anchors remain: $($legacyRavelryAnchors -join ', ')"
            }

            $line = Get-LineNumber -RelativePath $relativePath -Pattern "releaseSigningEnvNames|GoogleServicesJsonTaskActions|KNITTOOLS_RAVELRY|KNITTOOLS_ALLOW_EMBEDDED_RAVELRY_SECRETS"
            Add-Fail -Check $check -Message ($parts -join "; ") -RelativePath $relativePath -Line $line
        }
    } catch {
        Add-Fail -Check $check -Message $_.Exception.Message -RelativePath $relativePath
    }
}

function Test-FirebaseBoundary {
    $check = "firebase-boundary"
    $googleServicesPaths = @(
        "app/google-services.json",
        "app/src/debug/google-services.json",
        "app/src/release/google-services.json"
    )
    $gitignorePath = ".gitignore"
    $firstPath = "app/build.gradle.kts"
    $firstLine = $null

    try {
        $problems = @()
        foreach ($googleServicesPath in $googleServicesPaths) {
            $trackedGoogleServices = Invoke-Git -Arguments @("ls-files", "--", $googleServicesPath)
            if ($trackedGoogleServices.ExitCode -ne 0) {
                $problems += "git ls-files failed for $googleServicesPath"
                $firstPath = $gitignorePath
            } elseif ($trackedGoogleServices.Output.Count -gt 0) {
                $problems += "$googleServicesPath is tracked by git"
                $firstPath = $googleServicesPath
            }

            if (-not (Test-RepositoryIgnoreRule $googleServicesPath)) {
                $problems += ".gitignore does not cover $googleServicesPath"
                $firstPath = $gitignorePath
                $firstLine = Get-LineNumber -RelativePath $gitignorePath -Pattern "google-services\.json"
            }
        }
        $trackedVariantConfigs = Invoke-Git -Arguments @("ls-files", "--", ":(glob)app/src/**/google-services.json")
        if ($trackedVariantConfigs.ExitCode -ne 0) {
            $problems += "git ls-files failed for variant Google Services configuration"
        } else {
            foreach ($file in $trackedVariantConfigs.Output | Where-Object { $_ -notin $googleServicesPaths }) {
                $problems += "$file is tracked by git"
                $firstPath = $file
            }
        }

        $sourceManifest = "app/src/main/AndroidManifest.xml"
        $sourceApp = (Read-XmlFile $sourceManifest).DocumentElement.SelectSingleNode("application")
        $sourceNs = [Xml.XmlNamespaceManager]::new($sourceApp.OwnerDocument.NameTable)
        $sourceNs.AddNamespace("a", "http://schemas.android.com/apk/res/android")
        $sourceNs.AddNamespace("t", "http://schemas.android.com/tools")
        $disabled = $sourceApp.SelectNodes("meta-data[@a:name='firebase_crashlytics_collection_enabled']", $sourceNs)
        if ($disabled.Count -ne 1 -or $sourceApp.SelectSingleNode("meta-data[@t:node='removeAll']", $sourceNs) -or
            $disabled[0].GetAttribute('node', $sourceNs.LookupNamespace('t')) -eq 'remove' -or
            $disabled[0].GetAttribute('remove', $sourceNs.LookupNamespace('t')) -match '(?:^|,)\s*(?:\w+:)?value\s*(?:,|$)') {
            $problems += "Crashlytics default must be present in $sourceManifest"
            $firstPath = $sourceManifest
        }
        $transport = "service[@a:name='com.google.android.datatransport.runtime.backends.TransportBackendDiscovery']/meta-data"
        foreach ($selector in @(
            "meta-data[@a:name='firebase_crashlytics_collection_enabled' and @a:value='false']",
            "provider[@a:name='com.google.firebase.provider.FirebaseInitProvider' and @t:node='remove']",
            "$transport[@a:name='backend:com.google.android.datatransport.cct.CctBackendFactory' and @t:node='remove']",
            "$transport[@a:name='backend:com.finnvek.knittools.analytics.PrivacyTransportBackendFactory' and @a:value='cct']"
        )) {
            if ($sourceApp.SelectNodes($selector, $sourceNs).Count -ne 1) {
                $problems += "missing Firebase privacy declaration in $sourceManifest ($selector)"
                $firstPath = $sourceManifest
            }
        }
        $overlayPath = "app/src/release/AndroidManifest.xml"
        if (Test-Path -LiteralPath (Join-RepoPath $overlayPath)) {
            $overlayApp = (Read-XmlFile $overlayPath).DocumentElement.SelectSingleNode("application")
            if ($null -ne $overlayApp) {
                $tools = "http://schemas.android.com/tools"
                $discoveryName = "com.google.android.datatransport.runtime.backends.TransportBackendDiscovery"
                $backendName = "backend:com.finnvek.knittools.analytics.PrivacyTransportBackendFactory"
                foreach ($provider in $overlayApp.SelectNodes("provider")) {
                    if ((Get-AndroidAttribute $provider "name") -ceq "com.google.firebase.provider.FirebaseInitProvider" -and
                        $provider.GetAttribute("node", $tools) -notin @("remove", "removeAll")) {
                        $problems += "release overlay must not restore FirebaseInitProvider"
                        $firstPath = $overlayPath
                    }
                }
                $services = @($overlayApp.SelectNodes("service"))
                $removesDiscovery = @($services | Where-Object { $_.GetAttribute("node", $tools) -eq "removeAll" }).Count -gt 0
                foreach ($service in $services | Where-Object { (Get-AndroidAttribute $_ "name") -ceq $discoveryName }) {
                    foreach ($entry in $service.SelectNodes("meta-data")) {
                        $entryName = Get-AndroidAttribute $entry "name"
                        if ($entryName -cne $backendName -and $entry.GetAttribute("node", $tools) -notin @("remove", "removeAll") -and
                            ($entryName -ceq "backend:com.google.android.datatransport.cct.CctBackendFactory" -or
                                (Get-AndroidAttribute $entry "value") -cmatch '(?:^|,)\s*cct\s*(?:,|$)')) {
                            $removesDiscovery = $true
                        }
                    }
                    $backend = $service.SelectNodes("meta-data") |
                        Where-Object { (Get-AndroidAttribute $_ "name") -ceq $backendName } | Select-Object -First 1
                    $replacesMetadata = $service.GetAttribute("node", $tools) -in @("replace", "mergeOnlyAttributes") -or
                        @($service.SelectNodes("meta-data") | Where-Object { $_.GetAttribute("node", $tools) -eq "removeAll" }).Count -gt 0
                    $value = Get-AndroidAttribute $backend "value"
                    if ($service.GetAttribute("node", $tools) -eq "remove" -or
                        ($replacesMetadata -and $value -cne "cct") -or
                        ($null -ne $backend -and
                            (($value -and $value -cne "cct") -or
                                $backend.GetAttribute("node", $tools) -in @("remove", "removeAll") -or
                                ($backend.GetAttribute("node", $tools) -eq "replace" -and $value -cne "cct") -or
                                $backend.GetAttribute("remove", $tools) -match '(?:^|,)\s*\w+:value\s*(?:,|$)'))) {
                        $removesDiscovery = $true
                    }
                }
                if ($removesDiscovery) {
                    $problems += "release overlay must route legacy CCT jobs through the privacy filter"
                    $firstPath = $overlayPath
                }
                foreach ($entry in $overlayApp.SelectNodes("meta-data")) {
                    $nodeDirective = $entry.GetAttribute("node", "http://schemas.android.com/tools")
                    if ($nodeDirective -ne "removeAll" -and (Get-AndroidAttribute $entry "name") -cne "firebase_crashlytics_collection_enabled") { continue }
                    $value = Get-AndroidAttribute $entry "value"
                    if (($value -and $value -cne "false") -or
                        $entry.GetAttribute("node", "http://schemas.android.com/tools") -in @("remove", "removeAll") -or
                        ($entry.GetAttribute("node", "http://schemas.android.com/tools") -eq "replace" -and !$value) -or
                        $entry.GetAttribute("remove", "http://schemas.android.com/tools") -match '(?:^|,)\s*\w+:value\s*(?:,|$)') {
                        $problems += "release overlay must preserve the disabled Crashlytics default"
                        $firstPath = $overlayPath
                    }
                }
            }
        }
        $built = Get-BuiltReleaseManifestPath
        if ($built) {
            $app = (Read-XmlFile $built).DocumentElement.SelectSingleNode("application")
            $meta = @($app.SelectNodes("meta-data") | Where-Object {
                (Get-AndroidAttribute $_ "name") -eq "firebase_crashlytics_collection_enabled"
            })
            $providers = @($app.SelectNodes("provider") | ForEach-Object { Get-AndroidAttribute $_ "name" })
            $cct = @($app.SelectNodes("service") | Where-Object {
                (Get-AndroidAttribute $_ "name") -ceq "com.google.android.datatransport.runtime.backends.TransportBackendDiscovery"
            } | ForEach-Object { $_.SelectNodes("meta-data") } | Where-Object {
                (Get-AndroidAttribute $_ "value") -ceq "cct"
            } | ForEach-Object { Get-AndroidAttribute $_ "name" })
            if ($meta.Count -ne 1 -or (Get-AndroidAttribute $meta[0] "value") -ne "false" -or
                "com.google.firebase.provider.FirebaseInitProvider" -in $providers -or
                $cct.Count -ne 1 -or $cct[0] -ne "backend:com.finnvek.knittools.analytics.PrivacyTransportBackendFactory") {
                $problems += "merged release must keep Firebase startup closed and route legacy CCT jobs through the privacy filter"
                $firstPath = $built
            }
        }

        $appGradle = ((Get-CodeLines "app/build.gradle.kts").Text -join "`n")
        $catalog = ((Get-CodeLines "gradle/libs.versions.toml").Text -join "`n")
        $requiredAnchors = @(
            [pscustomobject]@{ Path = "app/build.gradle.kts"; Text = $appGradle; Anchor = 'apply(plugin = "com.google.gms.google-services")' },
            [pscustomobject]@{ Path = "app/build.gradle.kts"; Text = $appGradle; Anchor = "implementation(platform(libs.firebase.bom))" },
            [pscustomobject]@{ Path = "app/build.gradle.kts"; Text = $appGradle; Anchor = "implementation(libs.firebase.crashlytics)" },
            [pscustomobject]@{ Path = "gradle/libs.versions.toml"; Text = $catalog; Anchor = 'firebase-crashlytics = { group = "com.google.firebase", name = "firebase-crashlytics" }' },
            [pscustomobject]@{ Path = "gradle/libs.versions.toml"; Text = $catalog; Anchor = 'google-services = { id = "com.google.gms.google-services"' }
        )

        foreach ($anchor in $requiredAnchors) {
            if (-not $anchor.Text.Contains($anchor.Anchor)) {
                $problems += "missing Firebase/Google Services anchor '$($anchor.Anchor)'"
                if ($null -eq $firstLine) {
                    $firstPath = $anchor.Path
                    $firstLine = Get-LineNumber -RelativePath $anchor.Path -Pattern "firebase|google-services|GoogleServices"
                }
            }
        }

        if ($problems.Count -gt 0) {
            Add-Fail -Check $check -Message ($problems -join "; ") -RelativePath $firstPath -Line $firstLine
        } else {
            Add-Pass -Check $check -Message "Firebase Crashlytics and ignored Google Services config match contract"
        }
    } catch {
        Add-Fail -Check $check -Message $_.Exception.Message -RelativePath $firstPath -Line $firstLine
    }
}

function Test-DebugCredentialsIgnored {
    $check = "debug-credentials"
    $relativePath = ".gitignore"

    try {
        $tracked = Invoke-Git -Arguments @("ls-files", "--", "debug.credentials.properties")
        if ($tracked.ExitCode -ne 0) {
            Add-Fail -Check $check -Message "git ls-files failed" -RelativePath $relativePath
            return
        }
        if ($tracked.Output.Count -gt 0) {
            Add-Fail -Check $check -Message "debug.credentials.properties is tracked by git" -RelativePath "debug.credentials.properties"
            return
        }

        if (-not (Test-RepositoryIgnoreRule "debug.credentials.properties")) {
            $line = Get-LineNumber -RelativePath $relativePath -Pattern "debug\.credentials\.properties"
            Add-Fail -Check $check -Message ".gitignore does not cover debug.credentials.properties" -RelativePath $relativePath -Line $line
            return
        }

        Add-Pass -Check $check -Message "debug credentials are ignored and untracked"
    } catch {
        Add-Fail -Check $check -Message $_.Exception.Message -RelativePath $relativePath
    }
}

function Test-SentryBoundary {
    $check = "sentry-boundary"
    $problems = @()
    $firstPath = "app/build.gradle.kts"
    $firstLine = $null

    try {
        $gradleFiles = @(
            "build.gradle.kts",
            "app/build.gradle.kts",
            "baselineprofile/build.gradle.kts",
            "gradle/libs.versions.toml"
        ) | Where-Object { Test-Path -LiteralPath (Join-RepoPath $_) }
        $sentryAliases = @(
            foreach ($line in Get-CodeLines "gradle/libs.versions.toml") {
                if ($line.Text -match '^\s*([\w.-]+)\s*=\s*(?:["'']io\.sentry:|\{.*\b(?:group\s*=\s*["'']io\.sentry["'']|module\s*=\s*["'']io\.sentry:))') {
                    $Matches[1] -replace '[-_]', '.'
                }
            }
        )

        $catalogCode = (Get-CodeLines "gradle/libs.versions.toml").Text -join [Environment]::NewLine
        $bundleSection = [regex]::Match($catalogCode, '(?ms)^\s*\[bundles\]\s*(.*?)(?=^\s*\[\w+\]|\z)')
        $sentryBundles = foreach ($bundle in [regex]::Matches($bundleSection.Groups[1].Value, '(?m)^\s*([\w.-]+)\s*=\s*\[([^\]]*)\]')) {
            $members = [regex]::Matches($bundle.Groups[2].Value, '["'']([\w.-]+)["'']')
            if ($members | Where-Object { ($_.Groups[1].Value -replace '[-_]', '.') -in $sentryAliases }) {
                'bundles.' + ($bundle.Groups[1].Value -replace '[-_]', '.')
            }
        }

        foreach ($file in $gradleFiles) {
            $code = (@(Get-CodeLines $file | ForEach-Object { $_.Text }) -join "`n")
            $releaseConfiguration = '(?:implementation|api|releaseImplementation|runtimeOnly|releaseRuntimeOnly|compileOnly|releaseCompileOnly)'
            $releaseCallPattern = '(?<![\w.])(?:' + $releaseConfiguration + '\s*\(|add\s*\(\s*["'']' + $releaseConfiguration + '["'']\s*,)[^;{}]*?\)'
            $pluginPattern = '\bid\s*(?:\(\s*|=\s*)["'']io\.sentry(?:\.[\w.-]+)?["'']|alias\s*\(\s*libs\.plugins\.sentry\b'
            foreach ($match in [regex]::Matches($code, "$releaseCallPattern|$pluginPattern")) {
                $hasSentryAlias = [regex]::Matches($match.Value, '\blibs\.([\w.]+)') |
                    Where-Object {
                        $accessor = $_.Groups[1].Value
                        $alias = $accessor -replace '\.get$', ''
                        ($accessor -in $sentryAliases) -or ($accessor -in $sentryBundles) -or
                            ($alias -in $sentryAliases) -or ($alias -in $sentryBundles)
                    }
                if ($match.Value -match 'sentry' -or $hasSentryAlias) {
                    $problems += "release-visible Sentry dependency in $file"
                    if ($null -eq $firstLine) {
                        $firstPath = $file
                        $firstLine = 1 + [regex]::Matches($code.Substring(0, $match.Index), "`n").Count
                    }
                }
            }
        }

        foreach ($file in Get-RelativeFiles -RelativeDirectory "app/src/main" -Filter "*.kt") {
            foreach ($line in Get-CodeLines $file) {
                if ($line.Text -match 'io\.sentry|SentryAndroid') {
                    $problems += "main source imports or initializes Sentry in $file"
                    if ($null -eq $firstLine) {
                        $firstPath = $file
                        $firstLine = $line.Number
                    }
                }
            }
        }

        foreach ($file in Get-RelativeFiles -RelativeDirectory "app/src/release" -Filter "*.kt") {
            foreach ($line in Get-CodeLines $file) {
                if ($line.Text -match 'io\.sentry|SentryAndroid') {
                    $problems += "release source imports or initializes Sentry in $file"
                    if ($null -eq $firstLine) {
                        $firstPath = $file
                        $firstLine = $line.Number
                    }
                }
            }
        }

        $releaseInit = "app/src/release/java/com/finnvek/knittools/SentryInit.kt"
        if (-not (Test-Path -LiteralPath (Join-RepoPath $releaseInit))) {
            $problems += "release no-op SentryInit.kt not found"
            if ($null -eq $firstLine) {
                $firstPath = $releaseInit
            }
        }

        if ($problems.Count -gt 0) {
            Add-Fail -Check $check -Message ($problems -join "; ") -RelativePath $firstPath -Line $firstLine
        } else {
            Add-Pass -Check $check -Message "Sentry remains debug-only with release no-op source"
        }
    } catch {
        Add-Fail -Check $check -Message $_.Exception.Message -RelativePath $firstPath -Line $firstLine
    }
}

function Test-ForbiddenDependencies {
    $check = "forbidden-dependencies"
    $problems = @()
    $firstPath = "app/build.gradle.kts"
    $firstLine = $null

    try {
        $gradleFiles = @(
            "build.gradle.kts",
            "app/build.gradle.kts",
            "baselineprofile/build.gradle.kts",
            "gradle/libs.versions.toml"
        ) | Where-Object { Test-Path -LiteralPath (Join-RepoPath $_) }

        $denyPatterns = @(
            [pscustomobject]@{ Name = "Firebase AI dependency"; Pattern = 'firebase[-.]ai|firebase\.ai|firebase-ai|com\.google\.firebase.*ai' },
            [pscustomobject]@{ Name = "ML Kit dependency"; Pattern = 'com\.google\.mlkit|mlkit|ml-kit|play-services-mlkit' },
            [pscustomobject]@{ Name = "Gemini or Google Generative AI dependency"; Pattern = 'generativeai|generative-ai|gemini|google-ai-client' },
            [pscustomobject]@{ Name = "voice or speech dependency"; Pattern = 'speechrecognizer|speech-recognition|voice-command|text-to-speech|texttospeech|androidx\.speech' }
        )

        foreach ($file in $gradleFiles) {
            foreach ($line in Get-CodeLines $file) {
                foreach ($deny in $denyPatterns) {
                    if ($line.Text -match $deny.Pattern) {
                        $problems += "$($deny.Name) found in $file"
                        if ($null -eq $firstLine) {
                            $firstPath = $file
                            $firstLine = $line.Number
                        }
                    }
                }

                if ($line.Text -match '^\s*(implementation|api|runtimeOnly|compileOnly|debugImplementation|releaseImplementation|testImplementation|androidTestImplementation)\s*\(\s*libs\.firebase\.([A-Za-z0-9_.-]+)') {
                    $alias = $Matches[2]
                    if ($alias -notin @("bom", "crashlytics")) {
                        $problems += "unapproved Firebase dependency alias '$alias' found in $file"
                        if ($null -eq $firstLine) {
                            $firstPath = $file
                            $firstLine = $line.Number
                        }
                    }
                }

                if ($file -eq "gradle/libs.versions.toml" -and $line.Text -match '^\s*(firebase[-A-Za-z0-9_.]*)\s*=') {
                    $key = $Matches[1]
                    if ($key -notin @("firebaseBom", "firebase-bom", "firebase-crashlytics")) {
                        $problems += "unapproved Firebase catalog entry '$key' found in $file"
                        if ($null -eq $firstLine) {
                            $firstPath = $file
                            $firstLine = $line.Number
                        }
                    }
                }

                $remaining = $line.Text -creplace 'com\.google\.firebase:firebase-(?:bom|crashlytics)(?=[:"''])', ''
                $remaining = $remaining -creplace 'group\s*[:=]\s*["'']com\.google\.firebase["'']\s*,\s*name\s*[:=]\s*["'']firebase-(?:bom|crashlytics)["'']', ''
                $remaining = $remaining -creplace 'com\.google\.firebase\.crashlytics(?=["''])|^import com\.google\.firebase\.crashlytics\.buildtools\.gradle\.CrashlyticsExtension$', ''
                if ($remaining -match 'com\.google\.firebase') {
                    $problems += "unapproved direct Firebase dependency found in $file"
                    if ($null -eq $firstLine) {
                        $firstPath = $file
                        $firstLine = $line.Number
                    }
                }
            }
        }

        if ($problems.Count -gt 0) {
            Add-Fail -Check $check -Message ($problems -join "; ") -RelativePath $firstPath -Line $firstLine
        } else {
            Add-Pass -Check $check -Message "forbidden platform dependencies are absent"
        }
    } catch {
        Add-Fail -Check $check -Message $_.Exception.Message -RelativePath $firstPath -Line $firstLine
    }
}

function ConvertFrom-JavaPropertyEscapes {
    param([string]$Value)
    [regex]::Replace($Value, '\\(?:u([0-9a-fA-F]{4})|(.))', {
        param($escape)
        if ($escape.Groups[1].Success) {
            return [string][char][Convert]::ToInt32($escape.Groups[1].Value, 16)
        }
        switch -CaseSensitive ($escape.Groups[2].Value) {
            't' { "`t" }
            'n' { "`n" }
            'r' { "`r" }
            'f' { [string][char]12 }
            default { $escape.Groups[2].Value }
        }
    })
}

function Get-KnownRavelrySecretValues {
    $secretNames = @(
        "KNITTOOLS_RAVELRY_BASIC_AUTH_USER",
        "KNITTOOLS_RAVELRY_BASIC_AUTH_PASSWORD",
        "KNITTOOLS_RAVELRY_OAUTH2_CLIENT_ID",
        "KNITTOOLS_RAVELRY_OAUTH2_CLIENT_SECRET",
        "RAVELRY_CLIENT_ID",
        "RAVELRY_CLIENT_SECRET"
    )

    $values = [System.Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
    foreach ($name in $secretNames) {
        $value = [Environment]::GetEnvironmentVariable($name)
        if (-not [string]::IsNullOrWhiteSpace($value)) {
            $values.Add($value) | Out-Null
        }
    }

    $debugCredentialsPath = Join-RepoPath "debug.credentials.properties"
    if (Test-Path -LiteralPath $debugCredentialsPath) {
        $rawLines = @(Get-Content -LiteralPath $debugCredentialsPath -Encoding UTF8)
        for ($index = 0; $index -lt $rawLines.Count; $index++) {
            $line = $rawLines[$index]
            if ($line -match '^\s*[#!]') { continue }
            while ($index + 1 -lt $rawLines.Count -and [regex]::Match($line, '\\+$').Length % 2 -eq 1) {
                $line = $line.Substring(0, $line.Length - 1) + $rawLines[++$index].TrimStart()
            }
            if ($line -notmatch '^\s*((?:\\.|[^\s=:\\])+)\s*(?:[=:]\s*|\s+)(.*)$') {
                continue
            }

            $key = ConvertFrom-JavaPropertyEscapes $Matches[1].Trim()
            $rawValue = $Matches[2]
            if ($key -match '(?i)ravelry' -and $key -match '(?i)(secret|password|client|auth|token)') {
                foreach ($value in @($rawValue.Trim(), (ConvertFrom-JavaPropertyEscapes $rawValue))) {
                    if (-not [string]::IsNullOrWhiteSpace($value)) { $values.Add($value) | Out-Null }
                }
            }
        }
    }

    return @($values)
}

function Test-TextFileContainsSecret {
    param(
        [string]$RelativePath,
        [string[]]$Secrets
    )

    $path = Join-RepoPath $RelativePath
    try {
        $text = [System.IO.File]::ReadAllText($path)
        foreach ($secret in $Secrets) {
            if ($text.Contains($secret)) {
                return $true
            }
        }
    } catch {
        throw "Unable to read checked file: $RelativePath"
    }

    return $false
}

function Test-StreamContainsSecret {
    param([IO.Stream]$Stream, [string[]]$Needles)

    if ($Needles.Count -eq 0) { return $false }
    $encoding = [Text.Encoding]::GetEncoding(28591)
    $reader = [IO.StreamReader]::new($Stream, $encoding, $false, 8192, $true)
    try {
        $buffer = [char[]]::new(65536)
        $overlap = ($Needles | ForEach-Object { $_.Length } | Measure-Object -Maximum).Maximum - 1
        $tail = ''
        while (($read = $reader.Read($buffer, 0, $buffer.Length)) -gt 0) {
            $chunk = $tail + [string]::new($buffer, 0, $read)
            foreach ($needle in $Needles) {
                if ($chunk.IndexOf($needle, [StringComparison]::Ordinal) -ge 0) { return $true }
            }
            $tail = $chunk.Substring([Math]::Max(0, $chunk.Length - $overlap))
        }
        return $false
    } finally {
        $reader.Dispose()
    }
}

function Test-BinaryFileContainsSecret {
    param(
        [string]$RelativePath,
        [string[]]$Secrets
    )

    $path = Join-RepoPath $RelativePath
    if (-not (Test-Path -LiteralPath $path)) {
        throw "Checked binary file is missing: $RelativePath"
    }

    $byteEncoding = [System.Text.Encoding]::GetEncoding(28591)
    $needles = @(foreach ($secret in $Secrets) {
        if ($secret.Length -gt 0) {
            $byteEncoding.GetString([System.Text.Encoding]::UTF8.GetBytes($secret))
            $byteEncoding.GetString([System.Text.Encoding]::Unicode.GetBytes($secret))
        }
    })
    if ([System.IO.Path]::GetExtension($path).ToLowerInvariant() -in @('.apk', '.aab')) {
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        try {
            $archive = [System.IO.Compression.ZipFile]::OpenRead($path)
            try {
                foreach ($entry in $archive.Entries) {
                    $stream = $entry.Open()
                    try {
                        if (Test-StreamContainsSecret -Stream $stream -Needles $needles) {
                            return $true
                        }
                    } finally {
                        $stream.Dispose()
                    }
                }
            } finally {
                $archive.Dispose()
            }
        } catch {
            throw "Unable to read checked archive: $RelativePath"
        }
    }

    try {
        $stream = [IO.File]::OpenRead($path)
        try {
            return Test-StreamContainsSecret -Stream $stream -Needles $needles
        } finally {
            $stream.Dispose()
        }
    } catch {
        throw "Unable to read checked binary: $RelativePath"
    }
}

function Remove-SecretValuesFromDiagnostic {
    param([string]$Text, [string[]]$Secrets)

    foreach ($secret in ($Secrets | Sort-Object Length -Descending)) {
        $Text = $Text.Replace($secret, "[redacted]")
    }
    return $Text
}

function Test-KnownRavelrySecrets {
    $check = "known-ravelry-secrets"
    $secrets = $script:KnownRavelrySecrets

    try {
        if ($secrets.Count -eq 0) {
            Add-Pass -Check $check -Message "no known local or environment Ravelry secret values were provided for comparison"
            return
        }

        $textFiles = Get-RelativeFilesForRoots @(
            "app/src",
            "baselineprofile/src",
            "app/build/generated",
            "gradle.properties",
            "build.gradle.kts",
            "settings.gradle.kts",
            "app/build.gradle.kts",
            "baselineprofile/build.gradle.kts",
            "gradle/libs.versions.toml",
            "gradle/verification-metadata.xml"
        )

        $binaryFiles = Get-RelativeFilesForRoots @(
            "app/build/outputs/apk",
            "app/build/outputs/bundle"
        )

        $matches = @()
        foreach ($file in $textFiles) {
            if ((Test-TextFileContainsSecret -RelativePath $file -Secrets $secrets) -or
                (Test-BinaryFileContainsSecret -RelativePath $file -Secrets $secrets)) {
                $matches += $file
            }
        }
        foreach ($file in $binaryFiles) {
            if (Test-BinaryFileContainsSecret -RelativePath $file -Secrets $secrets) {
                $matches += $file
            }
        }

        if ($matches.Count -gt 0) {
            $firstPath = Remove-SecretValuesFromDiagnostic -Text $matches[0] -Secrets $secrets
            Add-Fail -Check $check -Message "known Ravelry secret value found in $($matches.Count) checked file(s); value redacted" -RelativePath $firstPath
        } else {
            Add-Pass -Check $check -Message "known Ravelry secret values are absent from checked sources, resources, generated constants, tests, APKs, and bundles"
        }
    } catch {
        $message = if ($secrets.Count -eq 0) {
            "Unable to load known Ravelry secret values for comparison"
        } else {
            Remove-SecretValuesFromDiagnostic -Text $_.Exception.Message -Secrets $secrets
        }
        Add-Fail -Check $check -Message $message
    }
}

function Test-MigrationPath {
    param(
        [int]$Start,
        [int]$Target,
        [object[]]$Edges
    )

    $current = $Start
    while ($current -lt $Target) {
        $next = $Edges |
            Where-Object { $_.From -eq $current -and $_.To -gt $current -and $_.To -le $Target } |
            Sort-Object To -Descending |
            Select-Object -First 1
        if ($null -eq $next) { return $false }
        $current = [int]$next.To
    }

    return $current -eq $Target
}

function Get-RegisteredManualMigrationEdges {
    param(
        [string]$SourceRoot,
        [string]$DatabaseText
    )

    $edges = @()
    $problems = @()
    $spreadListProcessed = $false

    $file = "$SourceRoot/com/finnvek/knittools/di/DatabaseModule.kt"
    $codeText = (Get-CodeLines $file | ForEach-Object { $_.Text }) -join "`n"
    $builderPattern = '(?s)\bfun\s+provideDatabase\s*\([^)]*\)\s*:\s*KnitToolsDatabase\s*=\s*Room\s*\.databaseBuilder\s*\([^)]*\bKnitToolsDatabase::class\.java[^)]*\)(?<chain>[^{};]*?)\.build\s*\(\s*\)'
    $builder = [regex]::Match($codeText, $builderPattern)
    if ($builder.Success) {
        foreach ($registration in [regex]::Matches($builder.Groups["chain"].Value, '(?s)\.addMigrations\s*\((.*?)\)')) {
            $arguments = $registration.Groups[1].Value

            foreach ($match in [regex]::Matches($arguments, '\bKnitToolsDatabase\.MIGRATION_(\d+)_(\d+)\b')) {
                $edges += [pscustomobject]@{ From = [int]$match.Groups[1].Value; To = [int]$match.Groups[2].Value }
            }

            if ($arguments -match '\*\s*KnitToolsDatabase\.ALL_MANUAL_MIGRATIONS\b' -and -not $spreadListProcessed) {
                $spreadListProcessed = $true
                # Parseri edellyttää Array<Migration>-tyyppistä arrayOf-listaa;
                # inline Migration(...)-alkiot tai muotoilun muutos voivat katkaista suljehaun.
                $manualMigrations = [regex]::Match(
                    $DatabaseText,
                    '(?s)ALL_MANUAL_MIGRATIONS\s*:\s*Array<Migration>.*?arrayOf\s*\((.*?)\)'
                )
                if (-not $manualMigrations.Success) {
                    $problems += "ALL_MANUAL_MIGRATIONS could not be parsed"
                } else {
                    foreach ($match in [regex]::Matches($manualMigrations.Groups[1].Value, '\bMIGRATION_(\d+)_(\d+)\b')) {
                        $edges += [pscustomobject]@{ From = [int]$match.Groups[1].Value; To = [int]$match.Groups[2].Value }
                    }
                }
            }

            $unparsedArguments = [regex]::Replace(
                $arguments,
                '\bKnitToolsDatabase\.MIGRATION_\d+_\d+\b|\*\s*KnitToolsDatabase\.ALL_MANUAL_MIGRATIONS\b',
                ""
            ) -replace '[\s,]', ''
            if (-not [string]::IsNullOrWhiteSpace($unparsedArguments)) {
                $problems += "unsupported addMigrations arguments in $file"
            }
        }
    }

    foreach ($edge in $edges) {
        $name = "MIGRATION_$($edge.From)_$($edge.To)"
        $decl = [regex]::Match($DatabaseText, "\bval\s+$name\b(?:\s*:\s*Migration)?\s*=\s*(?<rhs>object\s*:\s*Migration\s*\(\s*\d+\s*,\s*\d+\s*\)|(?<alias>\w+)\.migration\b)")
        $implementation = $decl.Groups['rhs'].Value
        if ($decl.Groups['alias'].Success) {
            $delegate = "$SourceRoot/com/finnvek/knittools/data/local/$($decl.Groups['alias'].Value).kt"
            $implementation = (Get-CodeLines $delegate).Text -join [Environment]::NewLine
            $implementation = [regex]::Match($implementation, '\bval\s+migration(?:\s*:\s*Migration)?\s*=\s*object\s*:\s*Migration\s*\(\s*\d+\s*,\s*\d+\s*\)').Value
        }
        if ($implementation -notmatch "Migration\s*\(\s*$($edge.From)\s*,\s*$($edge.To)\s*\)") {
            $problems += "$name does not declare the registered migration endpoints"
        }
    }

    if (-not $builder.Success) {
        $problems += "Room database builder could not be parsed"
    }

    [pscustomobject]@{
        Edges = @($edges | Sort-Object From, To -Unique)
        Problems = @($problems | Sort-Object -Unique)
    }
}

function Test-RoomSchema {
    $check = "room-schema"
    $sourceRoot = "app/src/main/java"
    $firstPath = $sourceRoot
    $firstLine = $null

    try {
        $declarationPattern = '(?m)^[ \t]*@(?:androidx\.room\.)?Database\s*\((?<options>(?:[^()]|(?<nested>\()|(?<-nested>\)))*)' +
            '(?(nested)(?!))\)\s*(?:(?:public|internal)\s+)?abstract\s+class\s+(?<class>[A-Za-z_][A-Za-z0-9_]*)\s*:\s*(?:androidx\.room\.)?RoomDatabase\b'
        $databases = @(
            foreach ($file in Get-RelativeFiles -RelativeDirectory $sourceRoot -Filter "*.kt") {
                $raw = Read-TextFile $file
                if ($raw -notmatch '@(?:androidx\.room\.)?Database\s*\(') { continue }
                $text = (Get-CodeLines $file).Text -join "`n"
                foreach ($declaration in [regex]::Matches($text, $declarationPattern)) {
                    [pscustomobject]@{
                        Path = $file
                        Text = $text
                        Options = $declaration.Groups["options"].Value
                        Class = $declaration.Groups["class"].Value
                    }
                }
            }
        )

        if ($databases.Count -eq 0) {
            Add-Fail -Check $check -Message "@Database class not found" -RelativePath $sourceRoot
            return
        }

        if ($databases.Count -gt 1) {
            Add-Fail -Check $check -Message "multiple @Database classes found; unable to identify the expected database" -RelativePath $sourceRoot
            return
        }

        $database = $databases[0]
        $databasePath = $database.Path
        $firstPath = $databasePath
        $databaseText = (Get-CodeLines $databasePath | ForEach-Object { $_.Text }) -join "`n"
        $versionMatch = [regex]::Match(
            $database.Options,
            '\bversion\s*=\s*([A-Za-z_][A-Za-z0-9_]*|\d(?:_*\d)*)\s*(?:,|$)'
        )
        if (-not $versionMatch.Success) {
            Add-Fail -Check $check -Message "database version could not be parsed" -RelativePath $databasePath -Line (Get-LineNumber -RelativePath $databasePath -Pattern "@Database")
            return
        }
        $versionExpression = $versionMatch.Groups[1].Value
        if ($versionExpression -match '^\d(?:_*\d)*$') {
            $version = [int]$versionExpression.Replace('_', '')
        } else {
            $escapedVersionName = [regex]::Escape($versionExpression)
            $constantMatch = [regex]::Match(
                $databaseText,
                "(?m)^\s*const\s+val\s+$escapedVersionName\s*=\s*(\d(?:_*\d)*)\s*$"
            )
            if (-not $constantMatch.Success) {
                Add-Fail -Check $check -Message "database version constant could not be resolved" -RelativePath $databasePath -Line (Get-LineNumber -RelativePath $databasePath -Pattern $versionExpression)
                return
            }
            $version = [int]$constantMatch.Groups[1].Value.Replace('_', '')
        }

        $problems = @()
        if ($database.Options -notmatch '\bexportSchema\s*=\s*true\b') {
            $problems += "exportSchema=true missing"
            $firstLine = Get-LineNumber -RelativePath $databasePath -Pattern "exportSchema"
        }

        $packageName = ""
        if ($databaseText -match '(?m)^\s*package\s+([A-Za-z0-9_.]+)') {
            $packageName = $Matches[1]
        }
        $className = $database.Class
        if ([string]::IsNullOrWhiteSpace($packageName)) {
            Add-Fail -Check $check -Message "database package/class could not be parsed" -RelativePath $databasePath
            return
        }

        $schemaRelativeDir = "app/schemas/$packageName.$className"
        $schemaDir = Join-RepoPath $schemaRelativeDir
        if (-not (Test-Path -LiteralPath $schemaDir)) {
            Add-Fail -Check $check -Message "schema directory missing for $packageName.$className" -RelativePath $schemaRelativeDir
            return
        }

        $schemaVersions = @()
        foreach ($schemaFile in Get-ChildItem -LiteralPath $schemaDir -File -Filter "*.json") {
            if ($schemaFile.BaseName -notmatch '^\d+$') { continue }
            $schemaVersion = [int]$schemaFile.BaseName
            try {
                $schema = Get-Content -LiteralPath $schemaFile.FullName -Raw | ConvertFrom-Json
                if ($schema.database.version -ne $schemaVersion) {
                    $problems += "schema export $($schemaFile.Name) has a mismatched database version"
                    $firstPath = "$schemaRelativeDir/$($schemaFile.Name)"
                }
            } catch {
                $problems += "schema export $($schemaFile.Name) is unreadable or invalid"
                $firstPath = "$schemaRelativeDir/$($schemaFile.Name)"
            }
            $schemaVersions += $schemaVersion
        }
        $schemaVersions = @($schemaVersions | Sort-Object -Unique)

        if ($version -notin $schemaVersions) {
            $problems += "schema export $version.json missing"
            if ($null -eq $firstLine) {
                $firstPath = $schemaRelativeDir
            }
        }

        if ($schemaVersions.Count -eq 0) {
            Add-Fail -Check $check -Message "no exported schema json files found" -RelativePath $schemaRelativeDir
            return
        }

        $edges = @()
        $activeOptions = $database.Options -replace '(?m)//[^\r\n]*', ''
        foreach ($match in [regex]::Matches($activeOptions, '\bAutoMigration\s*\(([^)]*)\)')) {
            $arguments = $match.Groups[1].Value
            $from = [regex]::Match($arguments, '\bfrom\s*=\s*(\d+)')
            $to = [regex]::Match($arguments, '\bto\s*=\s*(\d+)')
            if ($from.Success -and $to.Success) {
                $edges += [pscustomobject]@{ From = [int]$from.Groups[1].Value; To = [int]$to.Groups[1].Value }
            }
        }

        $manualMigrations = Get-RegisteredManualMigrationEdges -SourceRoot $sourceRoot -DatabaseText $databaseText
        $edges += @($manualMigrations.Edges)
        $problems += @($manualMigrations.Problems)

        $edges = @($edges | Sort-Object From, To -Unique)
        $startVersion = [int]($schemaVersions | Measure-Object -Minimum).Minimum
        if ($startVersion -gt 1) {
            Add-Warn -Check $check -Message "schema history starts at $startVersion; paths checked from every exported schema" -RelativePath $schemaRelativeDir
        }

        foreach ($sourceVersion in $schemaVersions | Where-Object { $_ -lt $version }) {
            if (-not (Test-MigrationPath -Start $sourceVersion -Target $version -Edges $edges)) {
                $problems += "migration path from $sourceVersion to $version is incomplete"
                if ($null -eq $firstLine) {
                    $firstLine = Get-LineNumber -RelativePath $databasePath -Pattern "MIGRATION_|AutoMigration"
                }
            }
        }

        if ($problems.Count -eq 0) {
            Add-Pass -Check $check -Message "version $version schema export and migration path are aligned"
        } else {
            Add-Fail -Check $check -Message ($problems -join "; ") -RelativePath $firstPath -Line $firstLine
        }
    } catch {
        Add-Fail -Check $check -Message $_.Exception.Message -RelativePath $firstPath -Line $firstLine
    }
}

function Test-WidgetOAuthBoundary {
    $check = "widget-oauth-boundary"
    $mainPath = "app/src/main/java/com/finnvek/knittools/MainActivity.kt"
    $validationPath = "app/src/main/java/com/finnvek/knittools/CounterLaunchValidation.kt"
    $requestPath = "app/src/main/java/com/finnvek/knittools/ui/navigation/CounterLaunchRequest.kt"
    $manifestPath = "app/src/main/AndroidManifest.xml"

    try {
        $mainText = ((Get-CodeLines $mainPath).Text -join "`n") -replace '\s*\.\s*', '.'
        $validationText = ((Get-CodeLines $validationPath).Text -join "`n")
        $requestText = ((Get-CodeLines $requestPath).Text -join "`n")
        $manifestText = Read-TextFile $manifestPath
        $warnings = @()
        $firstPath = $mainPath
        $firstLine = $null

        $anchors = @(
            [pscustomobject]@{ Path = $mainPath; Text = $mainText; Pattern = "counterLaunchValidation.requestFrom("; Message = "activity does not route widget intents through the validator" },
            [pscustomobject]@{ Path = $validationPath; Text = $validationText; Pattern = "CounterLaunchTokenStore.consumeLaunchId"; Message = "token store consumption symbol not found" },
            [pscustomobject]@{ Path = $mainPath; Text = $mainText; Pattern = "CounterLaunchTokenStore.issueLaunchId"; Message = "token issue symbol not found" },
            [pscustomobject]@{ Path = $requestPath; Text = $requestText; Pattern = "if (!intentData.isTrustedCounterLaunch) return null"; Message = "trusted launch guard not found" }
        )

        foreach ($anchor in $anchors) {
            if (-not $anchor.Text.Contains($anchor.Pattern)) {
                $warnings += $anchor.Message
                if ($null -eq $firstLine) {
                    $firstPath = $anchor.Path
                    $firstLine = Get-LineNumber -RelativePath $anchor.Path -Pattern ([regex]::Escape(($anchor.Pattern -split "\.", 2)[0]))
                }
            }
        }

        # Ravelry-OAuth poistettiin Androidista 2026-10-09: paluuosoite ei saa palata, koska
        # se ohittaisi laskurin avauksen token-portin ja toisi kirjautumisen takaisin sovellukseen.
        $oauthSurfaces = @(
            [pscustomobject]@{ Path = $mainPath; Text = $mainText; Pattern = "handleOAuthCallbackIfNeeded" },
            [pscustomobject]@{ Path = $mainPath; Text = $mainText; Pattern = "isOAuthCallback" },
            [pscustomobject]@{ Path = $requestPath; Text = $requestText; Pattern = "isOAuthCallback" },
            [pscustomobject]@{ Path = $manifestPath; Text = $manifestText; Pattern = "ravelry-auth-complete" }
        )
        foreach ($releasePath in @('app/src/release/AndroidManifest.xml', (Get-BuiltReleaseManifestPath))) {
            if ($releasePath -and (Test-Path -LiteralPath (Join-RepoPath $releasePath))) {
                $oauthSurfaces += [pscustomobject]@{
                    Path = $releasePath; Text = (Read-TextFile $releasePath); Pattern = 'ravelry-auth-complete'
                }
            }
        }
        foreach ($surface in $oauthSurfaces) {
            if ($surface.Text.Contains($surface.Pattern)) {
                $line = Get-LineNumber -RelativePath $surface.Path -Pattern ([regex]::Escape($surface.Pattern))
                Add-Fail -Check $check -Message "removed OAuth callback surface '$($surface.Pattern)' is back in $($surface.Path)" -RelativePath $surface.Path -Line $line
                return
            }
        }

        if ($warnings.Count -gt 0) {
            Add-Warn -Check $check -Message (($warnings -join "; ") + "; static drift detector only") -RelativePath $firstPath -Line $firstLine
        } else {
            Add-Pass -Check $check -Message "token gate anchors present and no OAuth callback surface"
        }
    } catch {
        Add-Fail -Check $check -Message ("unable to inspect widget boundary: " + $_.Exception.Message) -RelativePath $mainPath
    }
}

function Convert-ValuesDirectoryToLocale {
    param([string]$DirectoryName)

    if ($DirectoryName -eq "values") {
        return "en"
    }
    if (-not $DirectoryName.StartsWith("values-")) {
        return $null
    }

    $qualifier = $DirectoryName.Substring("values-".Length)
    $qualifier = $qualifier -replace '^mcc\d{3}(?:-|$)', '' -replace '^mnc\d{1,3}(?:-|$)', ''
    if ($qualifier -match '^([a-z]{2,3})(?:-r([A-Z]{2}))?(?:-|$)') {
        if ($Matches[1] -eq "car") { return $null }
        if ($Matches.ContainsKey(2)) {
            return "$($Matches[1])-$($Matches[2])"
        }
        return $Matches[1]
    }

    if ($qualifier -match '^b\+([a-z]{2,8}(?:\+[a-z0-9]{1,8})*)(?:-|$)') {
        return ($Matches[1] -replace '\+', '-')
    }

    return $null
}

function Test-LocaleParity {
    $check = "locale-parity"
    $localePath = "app/src/main/res/xml/locales_config.xml"
    $resPath = "app/src/main/res"

    try {
        $xml = Read-XmlFile $localePath
        $declared = @(
            $xml.DocumentElement.SelectNodes("locale") |
                ForEach-Object { Get-AndroidAttribute -Node $_ -Name "name" } |
                Where-Object { -not [string]::IsNullOrWhiteSpace($_) } |
                Sort-Object -Unique
        )

        $resDir = Join-RepoPath $resPath
        $actual = @(
            Get-ChildItem -LiteralPath $resDir -Directory -Filter "values*" |
                ForEach-Object { Convert-ValuesDirectoryToLocale -DirectoryName $_.Name } |
                Where-Object { -not [string]::IsNullOrWhiteSpace($_) } |
                Sort-Object -Unique
        )

        $comparison = Compare-SetValues -Actual @($actual | ForEach-Object { $_.ToLowerInvariant() }) -Expected @($declared | ForEach-Object { $_.ToLowerInvariant() })
        if ($comparison.Matches) {
            Add-Pass -Check $check -Message "locale declarations match language resource directories"
            return
        }

        $parts = @()
        if ($comparison.Missing.Count -gt 0) {
            $parts += "declared locale without resources: $($comparison.Missing -join ', ')"
        }
        if ($comparison.Extra.Count -gt 0) {
            $parts += "language resource directory without declaration: $($comparison.Extra -join ', ')"
        }

        $line = Get-LineNumber -RelativePath $localePath -Pattern "locale"
        Add-Fail -Check $check -Message ($parts -join "; ") -RelativePath $localePath -Line $line
    } catch {
        Add-Fail -Check $check -Message $_.Exception.Message -RelativePath $localePath
    }
}

$script:KnownRavelrySecrets = @()
$script:GitLocalVariableNames = @(git rev-parse --local-env-vars)
try {
    $script:KnownRavelrySecrets = @(Get-KnownRavelrySecretValues)
} catch {
    Add-Fail -Check "known-ravelry-secrets" -Message "Unable to load known Ravelry secret values for comparison"
    exit 1
}

Test-ManifestPermissions
Test-ManifestFlags
Test-ExportedSurface
Test-FileProviderRoots
Test-ReleaseGates
Test-FirebaseBoundary
Test-DebugCredentialsIgnored
Test-SentryBoundary
Test-ForbiddenDependencies
Test-KnownRavelrySecrets
Test-RoomSchema
Test-WidgetOAuthBoundary
Test-LocaleParity

$passed = @($Results | Where-Object { $_.Status -eq "PASS" }).Count
$warned = @($Results | Where-Object { $_.Status -eq "WARN" }).Count
$failed = @($Results | Where-Object { $_.Status -eq "FAIL" }).Count

Write-Output "release-surface: $passed passed, $warned warned, $failed failed"

if ($failed -gt 0) {
    exit 1
}

exit 0
