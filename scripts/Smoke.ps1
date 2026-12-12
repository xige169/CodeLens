#requires -Version 7.0
param(
    [ValidateRange(1,65535)][int] $Port = 8080,
    [ValidateSet('SUM','MAX','EVEN','ABS','LEAP')][string] $Task = 'SUM',
    [ValidateSet('AC','CE','RE','TLE','STYLE','LOGIC','BOUNDARY')][string] $Kind = 'BOUNDARY'
)
$ErrorActionPreference='Stop'
$base="http://127.0.0.1:$Port/api/v1"
$session=New-Object Microsoft.PowerShell.Commands.WebRequestSession
$examples=Get-Content -Raw -Encoding utf8 -LiteralPath (Join-Path $PSScriptRoot '../backend/src/main/resources/mock/fixtures.json') | ConvertFrom-Json
$fixture=$examples | Where-Object code -eq $Task
$sample=$fixture.examples | Where-Object kind -eq $Kind
if (-not $sample) { throw "本题支持 $($fixture.examples.kind -join ', ')" }

function Invoke-JudgePost([string] $Path, $Payload) {
    $csrf=Invoke-RestMethod -Uri "$base/auth/csrf" -WebSession $session
    $headers=@{'X-CSRF-TOKEN'=$csrf.token}
    $body=$Payload | ConvertTo-Json -Depth 5
    Invoke-RestMethod -Method Post -Uri "$base/$Path" -Headers $headers -WebSession $session -ContentType 'application/json; charset=utf-8' -Body $body
}

$account=@{username='demo-'+[guid]::NewGuid().ToString('N');password=[guid]::NewGuid().ToString('N')}
$null=Invoke-JudgePost 'auth/register' $account
$null=Invoke-JudgePost 'auth/login' $account
try {
    $page=Invoke-RestMethod -Uri "$base/problems?pageSize=100" -WebSession $session
    $problem=$page.items | Where-Object title -eq $fixture.title | Select-Object -First 1
    if (-not $problem) { throw '未找到对应的演示题目，请确认已初始化演示题目且已发布。' }
    $job=Invoke-JudgePost 'submissions' @{problemId=$problem.id;language='CPP17';sourceCode=$sample.source}
    $url="$base/evaluations/$($job.evaluationId)"
    $limit=(Get-Date).AddMinutes(3)
    do {
        Start-Sleep -Milliseconds 400
        $state=Invoke-RestMethod -Uri "$url/status" -WebSession $session
        if ((Get-Date) -gt $limit) { throw "等待超时，请查看评测 $($job.evaluationId)" }
    } until ($state.status -in @('COMPLETED','PARTIAL','FAILED'))
    $result=Invoke-RestMethod -Uri $url -WebSession $session
    $result | ConvertTo-Json -Depth 12
    if ($result.status -ne 'COMPLETED') { throw $result.failure }
    if ($Kind -eq 'CE' -and ($result.scoreValid -or $null -ne $result.totalScore)) {
        throw '编译失败时不应产生数值评分'
    }
} finally {
    $null=Invoke-JudgePost 'auth/logout' @{}
}
