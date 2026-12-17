param(
    [switch]$DryRun,
    [int]$Limit = 0,
    [string]$TargetRoot = "",
    [string]$SourceRoot = ""
)

Add-Type -AssemblyName System.Drawing

$pairs = if ($TargetRoot -and $SourceRoot) {
    @(@{ Source = $SourceRoot; Target = $TargetRoot })
} else {
    @(
        @{ Source = "E:\사진_동영상\디카사진"; Target = "C:\디지털액자_다찬재\디카사진" },
        @{ Source = "E:\사진_동영상\핸드폰사진"; Target = "C:\디지털액자_다찬재\핸드폰사진" }
    )
}

$totalScanned = 0
$alreadyHasGps = 0
$noSourceMatch = 0
$sourceNoGps = 0
$updatedCount = 0
$errorCount = 0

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
    foreach ($file in $targets) {
        $totalScanned++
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
            continue
        }

        $dstImg = $null
        $srcImg = $null
        try {
            $dstImg = [System.Drawing.Image]::FromFile($file.FullName)
            $hasGps = $dstImg.PropertyIdList -contains 0x0002
            if ($hasGps) {
                $alreadyHasGps++
                $dstImg.Dispose()
                continue
            }

            $srcImg = [System.Drawing.Image]::FromFile($srcPath)
            $gpsProps = $srcImg.PropertyItems | Where-Object { $_.Id -ge 0x0000 -and $_.Id -le 0x001F }
            if (-not $gpsProps -or ($gpsProps.Id -notcontains 0x0002)) {
                $sourceNoGps++
                $srcImg.Dispose()
                $dstImg.Dispose()
                continue
            }

            if ($DryRun) {
                $updatedCount++
                Write-Host "[주입 대상] $($file.FullName) <- $srcPath" -ForegroundColor Yellow
                $srcImg.Dispose()
                $dstImg.Dispose()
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
            $srcImg.Dispose(); $srcImg = $null
            $dstImg.Dispose(); $dstImg = $null

            Move-Item -Path $tmpPath -Destination $file.FullName -Force
            (Get-Item $file.FullName).LastWriteTime = $lastWrite
            $updatedCount++
        } catch {
            $errorCount++
            Write-Warning "실패: $($file.FullName) - $($_.Exception.Message)"
        } finally {
            if ($srcImg) { $srcImg.Dispose() }
            if ($dstImg) { $dstImg.Dispose() }
        }
    }
}

Write-Host "`n=== 완료 요약 ($(if ($DryRun) { 'DryRun' } else { '실제 반영' })) ===" -ForegroundColor Green
Write-Host "전체 re_* 스캔: $totalScanned"
Write-Host "이미 GPS 있음 (건너뜀): $alreadyHasGps"
Write-Host "원본 매칭 실패: $noSourceMatch"
Write-Host "원본에도 GPS 없음: $sourceNoGps"
Write-Host "GPS 주입 $(if ($DryRun) { '예정' } else { '완료' }): $updatedCount"
Write-Host "오류: $errorCount"
