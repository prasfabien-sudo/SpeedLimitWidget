<#
.SYNOPSIS
Prepare et soumet la fiche F-Droid de SpeedLimitWidget.

.DESCRIPTION
Sans parametre, le script controle la coherence des fichiers attendus par F-Droid,
met a jour fdroid/metadata/fr.speedlimitwidget.yml (version, versionCode, commit)
et genere le dossier dist/fdroid/ pret a etre joint a la demande de publication.

Options :
  -Check           controles seuls, aucune ecriture
  -FdroidDataPath  chemin d'un clone local de fdroiddata (ou de votre fork)
  -Submit          copie le YAML dans le clone fdroiddata, cree la branche et commite
  -Push            pousse la branche creee (ou le tag cree avec -Tag)
  -Tag             cree le tag v<versionName> dans le depot source
  -BuildRelease    lance gradlew assembleRelease avant les controles
  -Diagnose        etat lecture seule (git, version, fichiers, outils)

Le journal est ecrit dans deployer-fdroid.log.

.EXAMPLES
  .\deployer-fdroid.ps1 -Diagnose
  .\deployer-fdroid.ps1 -Check
  .\deployer-fdroid.ps1
  .\deployer-fdroid.ps1 -Tag -Push
  .\deployer-fdroid.ps1 -FdroidDataPath C:\Loisirs\fdroiddata -Submit
#>
[CmdletBinding()]
param(
    [switch]$Check,
    [switch]$Submit,
    [switch]$Push,
    [switch]$Tag,
    [switch]$BuildRelease,
    [switch]$Diagnose,
    [string]$FdroidDataPath
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$logPath = Join-Path $projectRoot 'deployer-fdroid.log'
$yamlRelative = 'fdroid\metadata\fr.speedlimitwidget.yml'
$bundleDir = Join-Path $projectRoot 'dist\fdroid'
$appId = 'fr.speedlimitwidget'
$repoSlug = 'prasfabien-sudo/SpeedLimitWidget'
$repoUrl = "https://github.com/$repoSlug"
$contactEmail = 'athenys.astro@gmail.com'
$donateUrl = 'https://paypal.me/fabienpras'
$fdroiddataUrl = 'https://gitlab.com/fdroid/fdroiddata'
$rfpUrl = 'https://gitlab.com/fdroid/rfp/-/issues'
$mrUrl = 'https://gitlab.com/fdroid/fdroiddata/-/merge_requests/new'

$script:logLines = New-Object System.Collections.Generic.List[string]
$script:errorCount = 0
$script:warningCount = 0

function Write-Log {
    param([string]$Message)
    Write-Host $Message
    $script:logLines.Add($Message)
}

function Save-Log {
    $script:logLines | Set-Content -LiteralPath $logPath -Encoding UTF8
}

function Add-Check {
    param([string]$Level, [string]$Message)
    switch ($Level) {
        'ERREUR' {
            $script:errorCount++
            Write-Log "[ERREUR]    $Message"
        }
        'ATTENTION' {
            $script:warningCount++
            Write-Log "[ATTENTION] $Message"
        }
        default {
            Write-Log "[OK]        $Message"
        }
    }
}

function Get-Text {
    param([string]$Path)
    if (-not (Test-Path -LiteralPath $Path)) { return '' }
    return (Get-Content -LiteralPath $Path -Raw -Encoding UTF8)
}

function Set-Text {
    param([string]$Path, [string]$Text)
    $directory = Split-Path -Parent $Path
    if ($directory -and -not (Test-Path -LiteralPath $directory)) {
        New-Item -ItemType Directory -Path $directory -Force | Out-Null
    }
    $encoding = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllText($Path, $Text, $encoding)
}

function Invoke-Git {
    param([string[]]$Arguments)
    # GIT_TERMINAL_PROMPT=0 : echouer au lieu d'ouvrir une fenetre de connexion.
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    $previousPrompt = $env:GIT_TERMINAL_PROMPT
    $env:GIT_TERMINAL_PROMPT = '0'
    try {
        Push-Location $projectRoot
        $output = @(& git @Arguments 2>&1 | ForEach-Object { "$_" })
        $exitCode = $LASTEXITCODE
    } finally {
        Pop-Location
        $env:GIT_TERMINAL_PROMPT = $previousPrompt
        $ErrorActionPreference = $previous
    }
    return [pscustomobject]@{ Output = $output; ExitCode = $exitCode }
}

function Get-VersionInfo {
    $gradle = Get-Text (Join-Path $projectRoot 'app\build.gradle.kts')
    $codeMatch = [regex]::Match($gradle, 'versionCode\s*=\s*(\d+)')
    $nameMatch = [regex]::Match($gradle, 'versionName\s*=\s*"([^"]+)"')
    $idMatch = [regex]::Match($gradle, 'applicationId\s*=\s*"([^"]+)"')
    if (-not $codeMatch.Success -or -not $nameMatch.Success) {
        throw 'versionCode ou versionName introuvable dans app/build.gradle.kts.'
    }
    return [pscustomobject]@{
        Code = [int]$codeMatch.Groups[1].Value
        Name = $nameMatch.Groups[1].Value
        AppId = if ($idMatch.Success) { $idMatch.Groups[1].Value } else { $appId }
    }
}

function Test-Release {
    param($Version)

    Write-Log "Controles F-Droid pour $($Version.Name) (versionCode $($Version.Code), $($Version.AppId))"

    $license = Get-Text (Join-Path $projectRoot 'LICENSE')
    if ($license.Length -eq 0) {
        Add-Check 'ERREUR' 'LICENSE absent.'
    } elseif ($license -notmatch 'GNU GENERAL PUBLIC LICENSE' -or $license -notmatch 'Version 3, 29 June 2007') {
        Add-Check 'ERREUR' 'LICENSE ne contient pas le texte de la GNU GPL v3.'
    } else {
        Add-Check 'OK' 'LICENSE : GNU GPL v3 present.'
    }

    $metaDir = Join-Path $projectRoot 'fastlane\metadata\android\fr-FR'
    $title = (Get-Text (Join-Path $metaDir 'title.txt')).Trim()
    $short = (Get-Text (Join-Path $metaDir 'short_description.txt')).Trim()
    $full = (Get-Text (Join-Path $metaDir 'full_description.txt')).Trim()
    if ($title.Length -eq 0) {
        Add-Check 'ERREUR' 'fastlane : title.txt vide ou absent.'
    } else {
        Add-Check 'OK' "Titre : $title"
    }
    if ($short.Length -eq 0) {
        Add-Check 'ERREUR' 'fastlane : short_description.txt vide ou absent.'
    } elseif ($short.Length -gt 80) {
        Add-Check 'ERREUR' "Resume trop long : $($short.Length) caracteres (80 au maximum)."
    } else {
        Add-Check 'OK' "Resume court : $($short.Length) caracteres."
    }
    if ($full.Length -eq 0) {
        Add-Check 'ERREUR' 'fastlane : full_description.txt vide ou absent.'
    } elseif ($full.Length -gt 4000) {
        Add-Check 'ERREUR' "Description trop longue : $($full.Length) caracteres (4000 au maximum)."
    } else {
        Add-Check 'OK' "Description complete : $($full.Length) caracteres."
    }

    $changelog = (Get-Text (Join-Path $metaDir ("changelogs\{0}.txt" -f $Version.Code))).Trim()
    if ($changelog.Length -eq 0) {
        Add-Check 'ERREUR' "Note de version absente : fastlane\metadata\android\fr-FR\changelogs\$($Version.Code).txt."
    } elseif ($changelog.Length -gt 500) {
        Add-Check 'ERREUR' "Note de version fr-FR trop longue : $($changelog.Length) caracteres (500 au maximum)."
    } elseif ($changelog -notmatch [regex]::Escape($Version.Name)) {
        Add-Check 'ATTENTION' "La note de version $($Version.Code).txt ne mentionne pas la version $($Version.Name)."
    } else {
        Add-Check 'OK' "Note de version fr-FR $($Version.Code).txt : $($changelog.Length) caracteres."
    }

    # Le modele de merge request F-Droid exige la locale en-US.
    $enDir = Join-Path $projectRoot 'fastlane\metadata\android\en-US'
    $enTitle = (Get-Text (Join-Path $enDir 'title.txt')).Trim()
    $enShort = (Get-Text (Join-Path $enDir 'short_description.txt')).Trim()
    $enFull = (Get-Text (Join-Path $enDir 'full_description.txt')).Trim()
    $enChangelog = (Get-Text (Join-Path $enDir ("changelogs\{0}.txt" -f $Version.Code))).Trim()
    if ($enTitle.Length -eq 0 -or $enShort.Length -eq 0 -or $enFull.Length -eq 0 -or $enChangelog.Length -eq 0) {
        Add-Check 'ERREUR' 'Locale en-US incomplete : title, short_description, full_description et note de version obligatoires.'
    } elseif ($enShort.Length -gt 80) {
        Add-Check 'ERREUR' "Resume en-US trop long : $($enShort.Length) caracteres (80 au maximum)."
    } elseif ($enChangelog.Length -gt 500) {
        Add-Check 'ERREUR' "Note de version en-US trop longue : $($enChangelog.Length) caracteres (500 au maximum)."
    } else {
        Add-Check 'OK' "Locale en-US complete : resume $($enShort.Length) caracteres, note de version $($enChangelog.Length) caracteres."
    }

    $scanned = @(
        (Join-Path $projectRoot 'app\src\main\res\values\strings.xml'),
        (Join-Path $metaDir 'title.txt'),
        (Join-Path $metaDir 'short_description.txt'),
        (Join-Path $metaDir 'full_description.txt'),
        (Join-Path $enDir 'short_description.txt'),
        (Join-Path $enDir 'full_description.txt')
    )
    $emojiFound = $false
    foreach ($path in $scanned) {
        if ((Get-Text $path) -match '[\uD800-\uDBFF]') { $emojiFound = $true }
    }
    if ($emojiFound) {
        Add-Check 'ATTENTION' 'Emoji detecte dans strings.xml ou la fiche fastlane (interdit par AGENTS.md).'
    } else {
        Add-Check 'OK' 'Aucun emoji dans les textes de l interface.'
    }

    $gradle = Get-Text (Join-Path $projectRoot 'app\build.gradle.kts')
    if ($gradle -match 'com\.google\.android\.gms|firebase|crashlytics|play-services|ads') {
        Add-Check 'ERREUR' 'Dependance proprietaire ou publicitaire detectee dans app/build.gradle.kts.'
    } else {
        Add-Check 'OK' 'Aucune dependance proprietaire ou publicitaire.'
    }

    $manifest = Get-Text (Join-Path $projectRoot 'app\src\main\AndroidManifest.xml')
    $sources = @(Get-ChildItem -Path (Join-Path $projectRoot 'app\src\main\java') -Recurse -File -Filter '*.kt' |
        ForEach-Object { Get-Text $_.FullName })
    $thirdParty = ($manifest -match '<queries') -or (($sources -join "`n") -match 'getLaunchIntentForPackage|getPackageInfo')
    if ($thirdParty) {
        Add-Check 'ERREUR' 'Reference a une autre application detectee (queries ou requete de paquet).'
    } else {
        Add-Check 'OK' 'Aucune dependance a une autre application.'
    }

    $yaml = Get-Text (Join-Path $projectRoot $yamlRelative)
    if ($yaml.Length -eq 0) {
        Add-Check 'ERREUR' "Modele de metadonnees absent : $yamlRelative."
    } else {
        $expectations = @(
            @{ Label = 'License'; Pattern = 'License:[ \t]*GPL-3\.0-or-later' },
            @{ Label = 'AuthorEmail'; Pattern = ('AuthorEmail:[ \t]*' + [regex]::Escape($contactEmail)) },
            @{ Label = 'Donate'; Pattern = ('Donate:[ \t]*' + [regex]::Escape($donateUrl)) },
            @{ Label = 'Repo'; Pattern = ('Repo:[ \t]*' + [regex]::Escape("$repoUrl.git")) },
            @{ Label = 'Categories'; Pattern = 'Categories:' }
        )
        foreach ($item in $expectations) {
            if ($yaml -match $item.Pattern) {
                Add-Check 'OK' "Metadonnees : $($item.Label) renseigne."
            } else {
                Add-Check 'ERREUR' "Metadonnees : $($item.Label) manquant ou incorrect."
            }
        }
        if ($yaml -match 'UpdateCheckMode:[ \t]*Tags' -and $yaml -match 'AutoUpdateMode:[ \t]*Version') {
            Add-Check 'OK' 'Mise a jour automatique : UpdateCheckMode Tags et AutoUpdateMode Version.'
        } else {
            Add-Check 'ATTENTION' 'Mise a jour automatique attendue par F-Droid : UpdateCheckMode: Tags et AutoUpdateMode: Version.'
        }
    }

    $branch = ((Invoke-Git -Arguments @('rev-parse', '--abbrev-ref', 'HEAD')).Output -join '').Trim()
    $status = @((Invoke-Git -Arguments @('status', '--porcelain')).Output | Where-Object { $_.Trim().Length -gt 0 })
    if ($status.Count -gt 0) {
        $level = if ($Submit) { 'ERREUR' } else { 'ATTENTION' }
        Add-Check $level "Modifications non validees ($($status.Count) fichiers) : committer avant de soumettre."
    } else {
        Add-Check 'OK' 'Arbre de travail Git propre.'
    }

    $remoteBranch = if ($branch -eq 'HEAD') { 'main' } else { $branch }
    $ahead = Invoke-Git -Arguments @('rev-list', '--count', "origin/$remoteBranch..HEAD")
    if ($ahead.ExitCode -ne 0) {
        Add-Check 'ATTENTION' "Branche distante origin/$remoteBranch introuvable : pousser le depot ($repoUrl)."
    } elseif ([int](($ahead.Output -join '').Trim()) -gt 0) {
        $level = if ($Submit) { 'ERREUR' } else { 'ATTENTION' }
        Add-Check $level "Commits locaux non pousses sur origin/$remoteBranch : F-Droid clone le depot GitHub."
    } else {
        Add-Check 'OK' "Branche $remoteBranch poussee sur origin."
    }

    $tagName = "v$($Version.Name)"
    $tagLookup = Invoke-Git -Arguments @('rev-parse', '--verify', '--quiet', "refs/tags/$tagName")
    if ($tagLookup.ExitCode -eq 0) {
        Add-Check 'OK' "Tag $tagName present."
    } else {
        Add-Check 'ATTENTION' "Tag $tagName absent : F-Droid attend un tag par version (.\deployer-fdroid.ps1 -Tag -Push)."
    }
}

function Update-Metadata {
    param($Version, [string]$Commit)

    $yamlPath = Join-Path $projectRoot $yamlRelative
    $original = Get-Text $yamlPath
    if ($original.Length -eq 0) { throw "Modele de metadonnees absent : $yamlRelative." }

    $updated = $original
    $updated = [regex]::Replace($updated, '(?m)^([ \t]*-[ \t]*versionName:[ \t]*).*$', "`${1}$($Version.Name)")
    $updated = [regex]::Replace($updated, '(?m)^([ \t]+versionCode:[ \t]*).*$', "`${1}$($Version.Code)")
    $updated = [regex]::Replace($updated, '(?m)^([ \t]+commit:[ \t]*).*$', "`${1}$Commit")
    $updated = [regex]::Replace($updated, '(?m)^(CurrentVersion:[ \t]*).*$', "`${1}$($Version.Name)")
    $updated = [regex]::Replace($updated, '(?m)^(CurrentVersionCode:[ \t]*).*$', "`${1}$($Version.Code)")
    if ($Tag) {
        $updated = [regex]::Replace($updated, '(?m)^UpdateCheckMode:[ \t]*.*$', 'UpdateCheckMode: Tags')
        $updated = [regex]::Replace($updated, '(?m)^AutoUpdateMode:[ \t]*.*$', 'AutoUpdateMode: Version')
    }
    if ($updated -eq $original) { return $false }
    Set-Text -Path $yamlPath -Text $updated
    return $true
}

function Write-Bundle {
    param($Version, [string]$Commit)

    if (-not (Test-Path -LiteralPath $bundleDir)) {
        New-Item -ItemType Directory -Path $bundleDir -Force | Out-Null
    }

    # Copie du YAML sans les commentaires d'en-tete, pour le depot fdroiddata.
    $yamlLines = @((Get-Text (Join-Path $projectRoot $yamlRelative)) -split "`r?`n" |
        Where-Object { $_ -notmatch '^[ \t]*#' })
    $first = 0
    while ($first -lt $yamlLines.Count -and $yamlLines[$first].Trim().Length -eq 0) { $first++ }
    $yamlBody = (($yamlLines[$first..($yamlLines.Count - 1)] -join "`n").TrimEnd()) + "`n"
    Set-Text -Path (Join-Path $bundleDir "$appId.yml") -Text $yamlBody

    $title = (Get-Text (Join-Path $projectRoot 'fastlane\metadata\android\fr-FR\title.txt')).Trim()
    $mrLines = @(
        "New app: $title",
        '',
        "Application ID: $appId",
        '',
        "Repository: $repoUrl",
        '',
        "Commit: $Commit",
        '',
        "Tag: v$($Version.Name)",
        '',
        "Version: $($Version.Name) (versionCode $($Version.Code))",
        '',
        'License: GPL-3.0-or-later',
        '',
        'Categories: Navigation',
        '',
        "Donate: $donateUrl",
        '',
        '## Abstract for new app inclusion',
        '',
        'SpeedLimitWidget alerts the driver when the speed exceeds the legal limit and shows',
        'a floating speed gauge bubble over other applications. Speed limits come from',
        'OpenStreetMap (ODbL) and are stored in offline tiles. No account, no ads, no',
        'tracker, no proprietary dependency, no dependency on any other installed app. I am',
        'the author of the application. The user interface is in French only; metadata is',
        'provided in fr-FR and en-US in fastlane/.',
        '',
        'The source repository has been public for less than 6 months, so the 6-month',
        'public maintenance rule needs an exception: the application is functional and',
        'actively maintained by me.',
        '',
        '## Notes',
        '',
        "- Metadata file: metadata/$appId.yml",
        '- Title, descriptions and changelogs are read from fastlane/metadata/android/',
        '- No screenshots yet; they will be added to the source repository later.'
    )
    Set-Text -Path (Join-Path $bundleDir 'MR_DESCRIPTION.md') -Text (($mrLines -join "`n") + "`n")

    $changelog = Get-Text (Join-Path $projectRoot ("fastlane\metadata\android\fr-FR\changelogs\{0}.txt" -f $Version.Code))
    if ($changelog.Length -gt 0) {
        Set-Text -Path (Join-Path $bundleDir 'changelog.txt') -Text $changelog
    }

    $procedureLines = @(
        "Demande de publication F-Droid pour $title ($appId, $($Version.Name), versionCode $($Version.Code))",
        '',
        "Commit epingle : $Commit",
        "Tag de version  : v$($Version.Name)",
        '',
        '1. Compte GitLab : https://gitlab.com/users/sign_up',
        '2. Fork de ' + $fdroiddataUrl + ' (namespace personnel, visibilite publique)',
        "3. Branche dediee dans le fork : add-$appId",
        "4. Ajouter metadata/$appId.yml (contenu du fichier $appId.yml de ce dossier)",
        '   - navigateur : Code > Branches > New branch, puis metadata > + > New file',
        '   - script : .\deployer-fdroid.ps1 -FdroidDataPath <clone> -Submit -Push',
        '     (mot de passe GitLab = jeton personnel, scope write_repository)',
        '5. Verifier la CI du fork : Build > Pipelines (fdroid lint)',
        '6. Merge request : ' + $mrUrl,
        "   source = fork + branche add-$appId, cible = fdroid/fdroiddata, branche master",
        "   titre = New app: $title, description = contenu de MR_DESCRIPTION.md",
        '   choisir le modele de description fdroiddata et cocher les cases',
        '7. Variante sans merge request (RFP) : ' + $rfpUrl,
        "8. Apres fusion : compilation et signature par F-Droid (24 a 48 h environ)",
        '',
        "Fichiers de cette demande : $appId.yml, MR_DESCRIPTION.md, changelog.txt"
    )
    Set-Text -Path (Join-Path $bundleDir 'PROCEDURE.md') -Text (($procedureLines -join "`n") + "`n")
}

function Invoke-GradleRelease {
    $gradlew = Join-Path $projectRoot 'gradlew.bat'
    if (-not (Test-Path -LiteralPath $gradlew)) {
        throw "Wrapper Gradle introuvable : $gradlew"
    }
    $previous = $ErrorActionPreference
    $ErrorActionPreference = 'Continue'
    Push-Location $projectRoot
    try {
        Write-Log 'Compilation release (gradlew assembleRelease)...'
        & $gradlew assembleRelease 2>&1 | ForEach-Object { Write-Log "$_" }
        $exitCode = $LASTEXITCODE
    } finally {
        Pop-Location
        $ErrorActionPreference = $previous
    }
    if ($exitCode -ne 0) { throw "Echec de gradlew assembleRelease (code $exitCode)." }
    Write-Log 'Compilation release terminee.'
}

function Invoke-Submit {
    param([string]$ClonePath, [string]$VersionName, [string]$Commit)

    if ([string]::IsNullOrWhiteSpace($ClonePath)) {
        throw 'Preciser -FdroidDataPath avec le chemin du clone local de fdroiddata.'
    }
    if (-not (Test-Path -LiteralPath $ClonePath)) {
        throw "Clone fdroiddata introuvable : $ClonePath"
    }
    $metaDir = Join-Path $ClonePath 'metadata'
    if (-not (Test-Path -LiteralPath $metaDir)) {
        throw "$ClonePath ne contient pas de dossier metadata : ce n'est pas un clone de fdroiddata."
    }
    $bundleYaml = Join-Path $bundleDir "$appId.yml"
    if (-not (Test-Path -LiteralPath $bundleYaml)) {
        throw 'Bundle absent : lancer d''abord .\deployer-fdroid.ps1.'
    }

    $dirty = @((Invoke-Git -Arguments @('-C', $ClonePath, 'status', '--porcelain')).Output |
        Where-Object { $_.Trim().Length -gt 0 })
    if ($dirty.Count -gt 0) {
        throw 'Le clone fdroiddata contient des modifications non validees.'
    }

    $remote = (((Invoke-Git -Arguments @('-C', $ClonePath, 'remote', 'get-url', 'origin')).Output) -join '').Trim()
    if ($remote -match 'gitlab\.com[:/]fdroid/fdroiddata') {
        Add-Check 'ATTENTION' 'Le clone pointe sur le depot officiel fdroiddata (lecture seule) : utiliser un clone de votre fork.'
    }

    $branch = "add-$appId"
    $existing = Invoke-Git -Arguments @('-C', $ClonePath, 'rev-parse', '--verify', '--quiet', "refs/heads/$branch")
    if ($existing.ExitCode -eq 0) {
        Invoke-Git -Arguments @('-C', $ClonePath, 'checkout', $branch) | Out-Null
    } else {
        Invoke-Git -Arguments @('-C', $ClonePath, 'checkout', '-b', $branch) | Out-Null
    }

    $targetFile = Join-Path $metaDir "$appId.yml"
    $isUpdate = Test-Path -LiteralPath $targetFile
    Copy-Item -LiteralPath $bundleYaml -Destination $targetFile -Force
    Invoke-Git -Arguments @('-C', $ClonePath, 'add', "metadata/$appId.yml") | Out-Null

    $staged = @((Invoke-Git -Arguments @('-C', $ClonePath, 'status', '--porcelain')).Output |
        Where-Object { $_.Trim().Length -gt 0 })
    if ($staged.Count -eq 0) {
        Write-Log 'Aucune modification a committer dans fdroiddata (fiche deja a jour).'
    } else {
        $message = if ($isUpdate) { "Update to $VersionName" } else { "New app: $appId" }
        $commitResult = Invoke-Git -Arguments @('-C', $ClonePath, 'commit', '-m', $message)
        if ($commitResult.ExitCode -ne 0) {
            $commitResult.Output | ForEach-Object { Write-Log "$_" }
            throw "Echec du commit dans fdroiddata (code $($commitResult.ExitCode))."
        }
        Write-Log "Commit cree sur $branch : $message (commit source $Commit)"
    }

    if ($Push) {
        $pushResult = Invoke-Git -Arguments @('-C', $ClonePath, 'push', '-u', 'origin', $branch)
        $pushResult.Output | ForEach-Object { Write-Log "$_" }
        if ($pushResult.ExitCode -ne 0) {
            throw "Echec du push de la branche $branch (code $($pushResult.ExitCode))."
        }
        Write-Log "Branche $branch poussee vers origin."
    } else {
        Write-Log "Branche $branch prete. Pousser avec : git -C `"$ClonePath`" push -u origin $branch"
    }
    Write-Log 'Ouvrir ensuite la merge request depuis votre fork vers fdroid/fdroiddata (branche master).'
}

try {
    $version = Get-VersionInfo

    if ($Diagnose) {
        $sha = ((Invoke-Git -Arguments @('rev-parse', 'HEAD')).Output -join '').Trim()
        $branch = ((Invoke-Git -Arguments @('rev-parse', '--abbrev-ref', 'HEAD')).Output -join '').Trim()
        $remote = ((Invoke-Git -Arguments @('remote', 'get-url', 'origin')).Output -join '').Trim()
        $status = @((Invoke-Git -Arguments @('status', '--porcelain')).Output | Where-Object { $_.Trim().Length -gt 0 })
        Write-Log 'Diagnostic F-Droid (lecture seule)'
        Write-Log "Version Gradle : $($version.Name) (versionCode $($version.Code), $($version.AppId))"
        Write-Log "Branche Git    : $branch"
        Write-Log "Commit HEAD    : $sha"
        Write-Log "Remote origin  : $remote"
        Write-Log "Fichiers modifies : $($status.Count)"
        $tracked = @(
            'LICENSE',
            'fastlane\metadata\android\fr-FR\title.txt',
            'fastlane\metadata\android\fr-FR\short_description.txt',
            'fastlane\metadata\android\fr-FR\full_description.txt',
            ("fastlane\metadata\android\fr-FR\changelogs\{0}.txt" -f $version.Code),
            $yamlRelative
        )
        foreach ($relative in $tracked) {
            $state = if (Test-Path -LiteralPath (Join-Path $projectRoot $relative)) { 'present' } else { 'absent' }
            Write-Log "  $relative : $state"
        }
        foreach ($tool in @('fdroid', 'docker', 'python', 'glab', 'gh')) {
            $command = Get-Command $tool -ErrorAction SilentlyContinue
            $state = if ($command) { $command.Source } else { 'absent' }
            Write-Log ("Outil {0} : {1}" -f $tool, $state)
        }
        Write-Log 'Rappel : fdroid lint est execute par la CI de la merge request ; aucun outil local n est requis.'
        Save-Log
        exit 0
    }

    if ($BuildRelease) { Invoke-GradleRelease }

    Test-Release -Version $version

    if ($Check) {
        Write-Log ("Resultat : {0} erreur(s), {1} avertissement(s)." -f $script:errorCount, $script:warningCount)
        if ($script:errorCount -gt 0) { throw 'Des controles bloquants ont echoue.' }
        Save-Log
        exit 0
    }

    if ($script:errorCount -gt 0) {
        Write-Log ("Resultat : {0} erreur(s), {1} avertissement(s)." -f $script:errorCount, $script:warningCount)
        throw 'Des controles bloquants ont echoue : corriger avant de continuer.'
    }

    $sha = ((Invoke-Git -Arguments @('rev-parse', 'HEAD')).Output -join '').Trim()
    if (Update-Metadata -Version $version -Commit $sha) {
        Write-Log "Metadonnees mises a jour : $yamlRelative (commit $sha)."
    } else {
        Write-Log 'Metadonnees deja a jour.'
    }

    if ($Tag) {
        $tagName = "v$($version.Name)"
        $existingTag = Invoke-Git -Arguments @('rev-parse', '--verify', '--quiet', "refs/tags/$tagName")
        if ($existingTag.ExitCode -eq 0) {
            Write-Log "Tag $tagName deja present."
        } else {
            $created = Invoke-Git -Arguments @('tag', $tagName)
            if ($created.ExitCode -ne 0) { throw "Echec de la creation du tag $tagName." }
            Write-Log "Tag $tagName cree."
        }
        if ($Push) {
            $tagPush = Invoke-Git -Arguments @('push', 'origin', $tagName)
            $tagPush.Output | ForEach-Object { Write-Log "$_" }
            if ($tagPush.ExitCode -ne 0) { throw "Echec du push du tag $tagName." }
            Write-Log "Tag $tagName pousse vers origin."
        }
    }

    Write-Bundle -Version $version -Commit $sha
    Write-Log "Bundle genere : $bundleDir"
    Write-Log ("Resultat : {0} erreur(s), {1} avertissement(s)." -f $script:errorCount, $script:warningCount)

    if ($Submit) {
        Invoke-Submit -ClonePath $FdroidDataPath -VersionName $version.Name -Commit $sha
    } else {
        Write-Log ''
        Write-Log 'Pour demander la publication (procedure detaillee : fdroid/README.md) :'
        Write-Log "  1. Pousser le depot source et le tag : git push origin main --follow-tags ($repoUrl)"
        Write-Log "  2. Creer un compte GitLab puis forker $fdroiddataUrl"
        Write-Log '  3. Cloner votre fork : git clone https://gitlab.com/<votre_compte>/fdroiddata.git'
        Write-Log '  4. Relancer ce script : .\deployer-fdroid.ps1 -FdroidDataPath <clone> -Submit -Push'
        Write-Log '     (ou ajouter le fichier directement dans le navigateur : metadata/fr.speedlimitwidget.yml)'
        Write-Log "  5. Ouvrir la merge request : $mrUrl"
        Write-Log '     titre New app: SpeedLimitWidget, modele de description fdroiddata coche'
        Write-Log "  6. Variante sans merge request (RFP) : $rfpUrl"
    }
    Save-Log
    exit 0
} catch {
    Write-Log "Erreur : $($_.Exception.Message)"
    Save-Log
    exit 1
}
