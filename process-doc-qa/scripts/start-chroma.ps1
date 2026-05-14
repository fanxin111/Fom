# 本机启动 Chroma：localhost:9090，数据目录为仓库根下 chroma_data
$ErrorActionPreference = "Stop"
$RepoRoot = Split-Path (Split-Path $PSScriptRoot -Parent) -Parent
$ChromaExe = Join-Path $RepoRoot "chroma_env\Scripts\chroma.exe"
$DataPath = Join-Path $RepoRoot "chroma_data"
if (-not (Test-Path $DataPath)) { New-Item -ItemType Directory -Path $DataPath | Out-Null }
if (-not (Test-Path $ChromaExe)) {
    Write-Error "未找到 chroma.exe: $ChromaExe （请确认 chroma_env 在 AIGptChart 根目录）"
}
& $ChromaExe run --host localhost --port 9090 --path $DataPath
