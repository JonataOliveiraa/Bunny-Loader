param([string]$W)
if (-not $W -or $W.Length -lt 20 -or -not (Test-Path -LiteralPath $W)) { "caminho invalido: '$W'"; exit 1 }
foreach ($rel in @('app\src\main\cpp\third_party\quickjs', 'terraria1456_assets\src\main\assets', 'licensing-classes', 'local\game-assets', 'local\sprites')) {
    $j = Join-Path $W $rel
    $i = Get-Item -LiteralPath $j -Force -ErrorAction SilentlyContinue
    if ($i -and $i.LinkType -eq 'Junction') { cmd /c rmdir "$j" }
}
$left = Get-ChildItem -LiteralPath $W -Recurse -Force -Attributes ReparsePoint -ErrorAction SilentlyContinue
if ($left.Count -gt 0) { "juncao sobrou em $W : nao apaguei"; exit 1 }
Remove-Item -LiteralPath ('\\?\' + $W) -Recurse -Force -Confirm:$false
"worktree apagada: $(-not (Test-Path -LiteralPath $W))"
