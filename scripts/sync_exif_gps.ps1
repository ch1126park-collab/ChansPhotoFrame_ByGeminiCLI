param(
    [switch]$DryRun,
    [int]$Limit = 0,
    [string]$TargetRoot = "",
    [string]$SourceRoot = "",
    [switch]$ResetState,
    [string]$StateFile = "$PSScriptRoot\sync_exif_gps_done.txt",
    [string]$LogFile = "$PSScriptRoot\sync_exif_gps_$(Get-Date -Format 'yyyyMMdd_HHmmss').log"
)

Add-Type -AssemblyName System.Drawing
Start-Transcript -Path $LogFile -Append | Out-Null
try {

if ($ResetState -and (Test-Path $StateFile)) {
    Remove-Item -Path $StateFile -Force
    Write-Host "[초기화] 처리 완료 목록($StateFile)을 삭제했습니다." -ForegroundColor Yellow
}

$processedSet = [System.Collections.Generic.HashSet[string]]::new([System.StringComparer]::OrdinalIgnoreCase)
if (Test-Path $StateFile) {
    Get-Content -Path $StateFile | Where-Object { $_ -ne "" } | ForEach-Object { [void]$processedSet.Add($_) }
    Write-Host "[상태 로드] 이미 처리된 파일 $($processedSet.Count)개를 건너뜁니다." -ForegroundColor Gray
}

$pairs = if ($TargetRoot -and $SourceRoot) {
    @(@{ Source = $SourceRoot; Target = $TargetRoot })
} else {
    @(
        @{ Source = "E:\사진_동영상\디카사진"; Target = "C:\디지털액자_다찬재\디카사진" },
        @{ Source = "E:\사진_동영상\핸드폰사진"; Target = "C:\디지털액자_다찬재\핸드폰사진" }
    )
}

$totalScanned = 0
$skippedDone = 0
$alreadyHasGps = 0
$noSourceMatch = 0
$sourceNoGps = 0
$updatedCount = 0
$errorCount = 0

function Open-ImageFast([string]$path) {
    $fs = [System.IO.File]::OpenRead($path)
    try {
        return @{ Stream = $fs; Image = [System.Drawing.Image]::FromStream($fs, $false, $false) }
    } catch {
        $fs.Dispose()
        throw
    }
}

foreach ($pair in $pairs) {
    $srcRoot = $pair.Source
    $dstRoot = $pair.Target
    if (-not (Test-Path $srcRoot) -or -not (Test-Path $dstRoot)) {
        Write-Warning "경로 없음: $srcRoot 또는 $dstRoot"
        continue
    }

    Write-Host "`n[인덱싱] 원본 폴더 스캔 중: $srcRoot" -ForegroundColor Cyan
    $sourceMap = @{}
    Get-ChildItem -Path $srcRoot -Recurse -File -Include *.jpg, *.jpeg, *.JPG, *.JPEG | ForEach-Object {
        $key = $_.BaseName.ToLowerInvariant()
        if (-not $sourceMap.ContainsKey($key)) {
            $sourceMap[$key] = $_.FullName
        }
    }
    Write-Host "원본 인덱싱 완료: $($sourceMap.Count)개" -ForegroundColor Gray

    Write-Host "[처리] 리사이즈 폴더 스캔 중: $dstRoot" -ForegroundColor Cyan
    $targets = Get-ChildItem -Path $dstRoot -Recurse -File -Include re_*.jpg, re_*.jpeg, re_*.JPG, re_*.JPEG
    if ($Limit -gt 0) { $targets = $targets | Select-Object -First $Limit }
    $targetTotal = @($targets).Count
    $idx = 0

    foreach ($file in $targets) {
        $idx++
        $totalScanned++

        if ($idx % 100 -eq 0 -or $idx -eq $targetTotal) {
            Write-Host "[진행] $idx / $targetTotal (주입: $updatedCount, 이미GPS: $alreadyHasGps, 기처리건너뜀: $skippedDone, 오류: $errorCount)" -ForegroundColor DarkCyan
        }

        if ($processedSet.Contains($file.FullName)) {
            $skippedDone++
            continue
        }

        $baseNoPrefix = ($file.BaseName -replace '^re_', '').ToLowerInvariant()
        $srcPath = $null
        if ($sourceMap.ContainsKey($baseNoPrefix)) {
            $srcPath = $sourceMap[$baseNoPrefix]
        } else {
            foreach ($k in $sourceMap.Keys) {
                if ($baseNoPrefix.Contains($k) -and $k.Length -ge 6) {
                    $srcPath = $sourceMap[$k]
                    break
                }
            }
        }

        if (-not $srcPath) {
            $noSourceMatch++
            if (-not $DryRun) { Add-Content -Path $StateFile -Value $file.FullName }
            continue
        }

        $dstWrap = $null
        $srcWrap = $null
        try {
            $dstWrap = Open-ImageFast $file.FullName
            $dstImg = $dstWrap.Image
            if ($dstImg.PropertyIdList -contains 0x0002) {
                $alreadyHasGps++
                if (-not $DryRun) { Add-Content -Path $StateFile -Value $file.FullName }
                continue
            }

            $srcWrap = Open-ImageFast $srcPath
            $srcImg = $srcWrap.Image
            $gpsProps = $srcImg.PropertyItems | Where-Object { $_.Id -ge 0x0000 -and $_.Id -le 0x001F }
            if (-not $gpsProps -or ($gpsProps.Id -notcontains 0x0002)) {
                $sourceNoGps++
                if (-not $DryRun) { Add-Content -Path $StateFile -Value $file.FullName }
                continue
            }

            if ($DryRun) {
                $updatedCount++
                Write-Host "[주입 예정] $($file.FullName) <- $srcPath" -ForegroundColor Yellow
                continue
            }

            foreach ($prop in $gpsProps) {
                $dstImg.SetPropertyItem($prop)
            }

            $tmpPath = "$($file.FullName).tmp.jpg"
            $jpegCodec = [System.Drawing.Imaging.ImageCodecInfo]::GetImageEncoders() | Where-Object { $_.MimeType -eq 'image/jpeg' }
            $encParams = New-Object System.Drawing.Imaging.EncoderParameters(1)
            $encParams.Param[0] = New-Object System.Drawing.Imaging.EncoderParameter([System.Drawing.Imaging.Encoder]::Quality, 95L)

            $lastWrite = $file.LastWriteTime
            $dstImg.Save($tmpPath, $jpegCodec, $encParams)
            $srcWrap.Image.Dispose(); $srcWrap.Stream.Dispose(); $srcWrap = $null
            $dstWrap.Image.Dispose(); $dstWrap.Stream.Dispose(); $dstWrap = $null

            Move-Item -Path $tmpPath -Destination $file.FullName -Force
            (Get-Item $file.FullName).LastWriteTime = $lastWrite
            Add-Content -Path $StateFile -Value $file.FullName
            $updatedCount++
            Write-Host "[주입 완료] $($file.FullName) <- $srcPath" -ForegroundColor Green
        } catch {
            $errorCount++
            Write-Warning "[오류] $($file.FullName) (원본: $srcPath) - $($_.Exception.Message)"
        } finally {
            if ($srcWrap) {
                if ($srcWrap.Image) { $srcWrap.Image.Dispose() }
                if ($srcWrap.Stream) { $srcWrap.Stream.Dispose() }
            }
            if ($dstWrap) {
                if ($dstWrap.Image) { $dstWrap.Image.Dispose() }
                if ($dstWrap.Stream) { $dstWrap.Stream.Dispose() }
            }
        }
    }
}

Write-Host "`n=== 완료 요약 ($(if ($DryRun) { 'DryRun' } else { '실제 반영' })) ===" -ForegroundColor Green
Write-Host "전체 re_* 스캔: $totalScanned"
Write-Host "기처리 건너뜀: $skippedDone"
Write-Host "이미 GPS 있음 (건너뜀): $alreadyHasGps"
Write-Host "원본 매칭 실패: $noSourceMatch"
Write-Host "원본에도 GPS 없음: $sourceNoGps"
Write-Host "GPS 주입 $(if ($DryRun) { '예정' } else { '완료' }): $updatedCount"
Write-Host "오류: $errorCount"
Write-Host "로그 파일: $LogFile" -ForegroundColor Gray
} finally {
    Stop-Transcript | Out-Null
}
