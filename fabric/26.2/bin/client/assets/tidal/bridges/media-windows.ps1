$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
Add-Type -AssemblyName System.Runtime.WindowsRuntime
Add-Type -TypeDefinition @'
using System.Collections.Generic;
using System.IO;
using System.Threading;

public sealed class TidalNowPlayingInputReader
{
    private readonly Queue<string> lines = new Queue<string>();
    private readonly object sync = new object();
    private bool completed;

    public TidalNowPlayingInputReader(TextReader input)
    {
        var thread = new Thread(() =>
        {
            string line;
            while ((line = input.ReadLine()) != null)
            {
                lock (sync) lines.Enqueue(line);
            }
            lock (sync) completed = true;
        });
        thread.IsBackground = true;
        thread.Name = "Tidal-NowPlayingInput";
        thread.Start();
    }

    public string ReadAvailable()
    {
        lock (sync) return lines.Count == 0 ? null : lines.Dequeue();
    }

    public bool IsCompleted
    {
        get { lock (sync) return completed && lines.Count == 0; }
    }
}
'@

function Wait-WinRt($Operation, [Type]$ResultType) {
    $asTask = [System.WindowsRuntimeSystemExtensions].GetMethods() |
        Where-Object { $_.Name -eq 'AsTask' -and $_.IsGenericMethod -and
            $_.GetParameters().Length -eq 1 } |
        Select-Object -First 1
    if ($null -eq $asTask) {
        throw 'Windows media operation adapter is unavailable.'
    }
    # Windows PowerShell 5.1 exposes WinRT async results as __ComObject.
    $task = $asTask.MakeGenericMethod($ResultType).Invoke($null, @($Operation))
    return $task.GetAwaiter().GetResult()
}

function Get-SessionManager {
    $operation = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows, ContentType=WindowsRuntime]::RequestAsync()
    $resultType = [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager, Windows, ContentType=WindowsRuntime]
    return Wait-WinRt $operation $resultType
}

function Get-CurrentState($Manager) {
    # Spotify desktop only (desktop and Store builds): ignore browsers and other players.
    $session = $null
    foreach ($candidate in $Manager.GetSessions()) {
        $appId = [string]$candidate.SourceAppUserModelId
        if ($appId -match '^(Spotify(?:\.exe)?|SpotifyAB\.SpotifyMusic_[A-Za-z0-9._-]+!Spotify)$') {
            $session = $candidate
            break
        }
    }
    if ($null -eq $session) {
        return @{
            title = ''; artist = ''; album = ''; app = ''; playing = $false
            position_ms = 0; duration_ms = 0; art = ''
        }
    }

    $properties = Wait-WinRt ($session.TryGetMediaPropertiesAsync()) (
        [Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties, Windows, ContentType=WindowsRuntime])
    $timeline = $session.GetTimelineProperties()
    $playback = $session.GetPlaybackInfo()
    $playbackStatus = $playback.PlaybackStatus.ToString()
    if ($playbackStatus -notin @('Playing', 'Paused')) {
        return @{
            title = ''; artist = ''; album = ''; app = ''; playing = $false
            position_ms = 0; duration_ms = 0; art = ''
        }
    }
    $position = [Math]::Max(0, [long]$timeline.Position.TotalMilliseconds)
    $duration = [Math]::Max(0, [long](
        $timeline.EndTime.TotalMilliseconds - $timeline.StartTime.TotalMilliseconds))
    $duration = [Math]::Min(86400000, $duration)
    if ($duration -gt 0) { $position = [Math]::Min($position, $duration) }
    $cover = ''
    if ($null -ne $properties.Thumbnail) {
        $stream = $null
        try {
            $stream = Wait-WinRt ($properties.Thumbnail.OpenReadAsync()) (
                [Windows.Storage.Streams.IRandomAccessStreamWithContentType, Windows, ContentType=WindowsRuntime])
            $length = if ($stream.Size -le 2097152) {
                [uint32]$stream.Size
            } else {
                [uint32]0
            }
            if ($length -gt 0) {
                $reader = [Windows.Storage.Streams.DataReader, Windows, ContentType=WindowsRuntime]::new(
                    $stream.GetInputStreamAt(0))
                try {
                    [void](Wait-WinRt ($reader.LoadAsync($length)) ([uint32]))
                    $bytes = New-Object byte[] $length
                    [void]$reader.ReadBytes($bytes)
                    $cover = [Convert]::ToBase64String($bytes)
                }
                finally {
                    $reader.Dispose()
                }
            }
        }
        catch {
            $cover = ''
        }
        finally {
            if ($null -ne $stream) { $stream.Dispose() }
        }
    }
    $artist = ''
    if ($null -ne $properties.Artist) { $artist = [string]$properties.Artist }
    $album = ''
    if ($null -ne $properties.AlbumTitle) { $album = [string]$properties.AlbumTitle }
    $app = ''
    if ($null -ne $session.SourceAppUserModelId) {
        $app = [string]$session.SourceAppUserModelId
    }
    return @{
        title = [string]$properties.Title
        artist = $artist
        album = $album
        app = $app
        playing = $playbackStatus -eq 'Playing'
        position_ms = $position
        duration_ms = $duration
        art = $cover
        session = $session
    }
}

function Write-State($State, $IncludeArt) {
    $result = @{
        title = [string]$State.title
        artist = [string]$State.artist
        album = [string]$State.album
        app = [string]$State.app
        playing = [bool]$State.playing
        position_ms = [long]$State.position_ms
        duration_ms = [long]$State.duration_ms
    }
    if ($IncludeArt) { $result.art = [string]$State.art }
    [Console]::Out.WriteLine(($result | ConvertTo-Json -Compress -Depth 3))
    [Console]::Out.Flush()
}

function Handle-Command($Line, $State) {
    if ($Line -eq 'playpause' -and $null -ne $State.session) {
        [void]$State.session.TryTogglePlayPauseAsync()
    }
    elseif ($Line -eq 'next' -and $null -ne $State.session) {
        [void]$State.session.TrySkipNextAsync()
    }
    elseif ($Line -eq 'prev' -and $null -ne $State.session) {
        [void]$State.session.TrySkipPreviousAsync()
    }
    elseif ($Line -match '^seek:([0-9]{1,9})$' -and $null -ne $State.session) {
        $position = [Math]::Min([long]$Matches[1], [long]$State.duration_ms)
        [void]$State.session.TryChangePlaybackPositionAsync($position * 10000)
    }
}

$inputReader = [TidalNowPlayingInputReader]::new([Console]::In)
$previous = ''
$previousIdentity = ''
$current = @{
    title = ''; artist = ''; album = ''; app = ''; playing = $false
    position_ms = 0; duration_ms = 0; art = ''; session = $null
}
$manager = $null
while ($true) {
    $command = $inputReader.ReadAvailable()
    while ($null -ne $command) {
        if ($command -in @('playpause', 'next', 'prev') -or
            $command -match '^seek:[0-9]{1,9}$') {
            Handle-Command $command $current
        }
        $command = $inputReader.ReadAvailable()
    }
    if ($inputReader.IsCompleted) { break }

    try {
        if ($null -eq $manager) { $manager = Get-SessionManager }
        $current = Get-CurrentState $manager
        $identity = @($current.title, $current.artist, $current.album, $current.app) -join
            [char]31
        $positionBucket = [Math]::Floor($current.position_ms / 1000)
        $signature = @($identity, $current.playing, $positionBucket,
            $current.duration_ms) -join [char]31
        if ($signature -ne $previous) {
            Write-State $current ($identity -ne $previousIdentity)
            $previous = $signature
            $previousIdentity = $identity
        }
    }
    catch {
        $manager = $null
        $current = @{
            title = ''; artist = ''; album = ''; app = ''; playing = $false
            position_ms = 0; duration_ms = 0; art = ''; session = $null
        }
        $identity = ''
        if ($previous -ne 'idle') {
            Write-State $current $true
            $previous = 'idle'
            $previousIdentity = ''
        }
    }
    Start-Sleep -Milliseconds 1000
}
