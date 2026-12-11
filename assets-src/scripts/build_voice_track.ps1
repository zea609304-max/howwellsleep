<#
    从分段 TTS 音频合成整条引导音轨（固定槽位拼接法，全程零变速）

    原理
    ----
    男女声同一段文案的时长不同（同一句话，两个人念的快慢不一样）。
    如果为了对齐去拉伸（atempo），音色会发尖、发闷，助眠场景根本不能用。
    所以这里不拉伸，改成"等长槽位"：
        槽位长度 = max(女声时长, 男声时长) + 静音留白(默认 12 秒)
    较短的一方在末尾补静音，两轨总长天然一致，且都能对上同一组书签。

    用法
    ----
    .\build_voice_track.ps1
    .\build_voice_track.ps1 -SegmentDir D:\segs -OutDir D:\out -SilenceSeconds 10

    输入目录需包含 女声_01_xxx.ogg .. 女声_09_xxx.ogg 与对应 男声_xx_xxx.ogg
    输出：female_full.ogg / male_full.ogg + bookmarks.json
#>
param(
    [string]$SegmentDir = (Join-Path $PSScriptRoot '..\segments'),
    [string]$OutDir = (Join-Path $PSScriptRoot '..\build'),
    [int]$SilenceSeconds = 12,
    [double]$LeadInSeconds = 3.0,
    [double]$LoudnessLufs = -18.0,
    [int]$SampleRate = 24000,
    [int]$BitrateKbps = 40
)

$ErrorActionPreference = 'Stop'
$ffmpeg = (Get-Command ffmpeg -ErrorAction SilentlyContinue)
$ffprobe = (Get-Command ffprobe -ErrorAction SilentlyContinue)
if (-not $ffmpeg) { throw '找不到 ffmpeg，请先安装并加入 PATH' }
if (-not $ffprobe) { throw '找不到 ffprobe，请先安装并加入 PATH' }

$SegmentDir = (Resolve-Path -LiteralPath $SegmentDir).Path
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

function Get-Duration([string]$Path) {
    $d = & $ffprobe.Source -v error -show_entries format=duration -of csv=p=0 $Path
    return [double]$d
}

$voices = @{ 'female' = '女声'; 'male' = '男声' }
$segments = @()
foreach ($n in 1..9) {
    $nn = '{0:D2}' -f $n
    $row = @{ index = $n }
    foreach ($key in $voices.Keys) {
        $f = Get-ChildItem -LiteralPath $SegmentDir -Filter "$($voices[$key])_$nn*" |
             Select-Object -First 1
        if (-not $f) { throw "缺少第 $n 段的 $($voices[$key]) 文件" }
        $row[$key] = $f
        $row["${key}_dur"] = Get-Duration $f.FullName
    }
    $row['slot'] = [math]::Max($row.female_dur, $row.male_dur) + $SilenceSeconds
    $segments += [pscustomobject]$row
}

# 书签 = 前导 + 之前所有槽位之和
$bookmarks = @()
$cursor = $LeadInSeconds
$labels = @('预备式','头皮面部','颈肩','双臂双手','胸腔背部','腹部骨盆','双腿双脚','全身沉浸','聆听入睡')
foreach ($s in $segments) {
    $bookmarks += [pscustomobject]@{ at = [math]::Round($cursor, 1); label = $labels[$s.index - 1] }
    $cursor += $s.slot
}
$total = [math]::Round($cursor, 3)

Write-Host ("前导 {0}s + 9 个槽位 = 总长 {1}s" -f $LeadInSeconds, $total)

# 前导静音
$leadWav = Join-Path $OutDir '_lead.wav'
& $ffmpeg.Source -y -v error -f lavfi -i "anullsrc=r=${SampleRate}:cl=mono" `
    -t $LeadInSeconds -c:a pcm_s16le $leadWav

foreach ($key in $voices.Keys) {
    $parts = @($leadWav)
    foreach ($s in $segments) {
        $src = if ($key -eq 'female') { $s.female } else { $s.male }
        if (-not $src) { throw "第 $($s.index) 段的 $key 音频读取失败" }
        $wav = Join-Path $OutDir ("_part_{0}_{1:D2}.wav" -f $key, $s.index)
        # apad 补静音到槽位长度；不做任何变速
        & $ffmpeg.Source -y -v error -i $src.FullName `
            -af "apad=whole_dur=$($s.slot)" -ar $SampleRate -ac 1 -c:a pcm_s16le $wav
        $parts += $wav
    }

    $listFile = Join-Path $OutDir ("_concat_{0}.txt" -f $key)
    ($parts | ForEach-Object { "file '{0}'" -f ($_ -replace '\\', '/') }) |
        Set-Content -LiteralPath $listFile -Encoding utf8

    $outOgg = Join-Path $OutDir ("{0}_full.ogg" -f $key)
    & $ffmpeg.Source -y -v error -f concat -safe 0 -i $listFile `
        -af "loudnorm=I=${LoudnessLufs}:TP=-2:LRA=7" `
        -ar $SampleRate -ac 1 -c:a libopus -b:a "${BitrateKbps}k" $outOgg

    $dur = Get-Duration $outOgg
    Write-Host ("{0}: {1} 秒  ->  {2}" -f $key, [math]::Round($dur, 3), $outOgg)
    if ($key -eq 'female') { $script:measuredMs = [int]($dur * 1000) }

    $parts | Where-Object { $_ -ne $leadWav } | Remove-Item -Force -ErrorAction SilentlyContinue
}

$manifest = [pscustomobject]@{
    durationMs = $measuredMs
    bookmarks  = $bookmarks
    segments   = $segments | ForEach-Object {
        [pscustomobject]@{
            index = $_.index
            slot  = [math]::Round($_.slot, 3)
            female = [math]::Round($_.female_dur, 3)
            male   = [math]::Round($_.male_dur, 3)
        }
    }
}
$manifest | ConvertTo-Json -Depth 5 |
    Set-Content -LiteralPath (Join-Path $OutDir 'bookmarks.json') -Encoding utf8

Write-Host ''
Write-Host '书签位置（毫秒）:'
$bookmarks | ForEach-Object { Write-Host ("  {0,7:N0}  {1}" -f ($_.at * 1000), $_.label) }
Write-Host ("总长 {0} ms" -f $measuredMs)

