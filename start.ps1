param([switch]$Demo, [switch]$Build)
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot

$javaCandidates = @()
foreach ($javaHomePath in @($env:CAMPUSFLOW_JAVA_HOME, $env:JAVA_HOME)) {
    if ($javaHomePath) { $javaCandidates += Join-Path $javaHomePath 'bin\java.exe' }
}
$pathJava = Get-Command java.exe -ErrorAction SilentlyContinue
if ($pathJava) { $javaCandidates += $pathJava.Source }
$ideaInstallations = Get-ChildItem -LiteralPath 'D:\JAVA\IDEA' -Directory -Filter 'IntelliJ IDEA*' -ErrorAction SilentlyContinue | Sort-Object Name -Descending
foreach ($ideaInstallation in $ideaInstallations) {
    $javaCandidates += Join-Path $ideaInstallation.FullName 'jbr\bin\java.exe'
}
$runtime = $null
foreach ($candidate in $javaCandidates) {
    if (-not (Test-Path -LiteralPath $candidate -PathType Leaf)) { continue }
    $versionText = & {
        $ErrorActionPreference = 'Continue'
        & $candidate -version 2>&1 | Out-String
    }
    if ($versionText -match 'version "(\d+)' -and [int]$Matches[1] -ge 17) {
        $runtime = $candidate
        break
    }
}
if (-not $runtime) { throw '需要 JDK 17 或更新版本。可以用 CAMPUSFLOW_JAVA_HOME 指定路径。' }

$jar = Join-Path $PSScriptRoot 'target\campusflow-1.0.0.jar'
if ($Build -or -not (Test-Path -LiteralPath $jar -PathType Leaf)) {
    $javaHomeCandidate = Split-Path -Parent (Split-Path -Parent $runtime)
    if (Test-Path -LiteralPath (Join-Path $javaHomeCandidate 'bin\javac.exe') -PathType Leaf) {
        $env:JAVA_HOME = $javaHomeCandidate
    } else {
        # runtime 可能来自 PATH 中的 javapath 软链接，此时不能把它当成 JAVA_HOME；让 Maven 自己从 PATH 查找 JDK。
        Remove-Item Env:JAVA_HOME -ErrorAction SilentlyContinue
    }
    & mvn --batch-mode --no-transfer-progress package
    if ($LASTEXITCODE -ne 0) { throw 'Maven 构建失败。' }
}
if (-not $Demo -and -not (Test-Path -LiteralPath '.env' -PathType Leaf)) {
    throw '请根据 .env.example 配置本机 MySQL 和邮件服务，或使用 -Demo 体验。'
}

function Test-LocalDatabasePort([int]$port) {
    $socket = [Net.Sockets.TcpClient]::new()
    try {
        return $socket.ConnectAsync('127.0.0.1', $port).Wait(700) -and $socket.Connected
    } catch { return $false }
    finally { $socket.Dispose() }
}

$localData = Join-Path $PSScriptRoot 'instance\mysql'
if (-not $Demo -and (Test-Path -LiteralPath $localData -PathType Container)) {
    $portLine = Get-Content -LiteralPath '.env' | Where-Object { $_ -match '^CAMPUSFLOW_MYSQL_PORT=\d+$' } | Select-Object -First 1
    if ($portLine) {
        $mysqlPort = [int]($portLine.Split('=')[1])
        if (-not (Test-LocalDatabasePort $mysqlPort)) {
            $mysqlHome = $env:CAMPUSFLOW_MYSQL_HOME
            if (-not $mysqlHome) { $mysqlHome = 'C:\Program Files\MySQL\MySQL Server 8.0' }
            $mysqld = Join-Path $mysqlHome 'bin\mysqld.exe'
            if (-not (Test-Path -LiteralPath $mysqld -PathType Leaf)) { throw '找不到本地 MySQL 8.0，请设置 CAMPUSFLOW_MYSQL_HOME。' }
            $errorLog = Join-Path $PSScriptRoot 'instance\mysql.log'
            $pidFile = Join-Path $PSScriptRoot 'instance\mysqld.pid'
            $serverArgs = @('--no-defaults', ('--basedir="' + $mysqlHome + '"'), ('--datadir="' + $localData + '"'),
                "--port=$mysqlPort", '--bind-address=127.0.0.1', '--mysqlx=OFF', '--skip-name-resolve',
                '--local-infile=OFF', '--disable-log-bin', ('--log-error="' + $errorLog + '"'), ('--pid-file="' + $pidFile + '"'))
            $mysql = Start-Process -FilePath $mysqld -ArgumentList $serverArgs -WindowStyle Hidden -PassThru
            $ready = $false
            for ($attempt = 0; $attempt -lt 25; $attempt++) {
                if (Test-LocalDatabasePort $mysqlPort) { $ready = $true; break }
                $mysql.Refresh()
                if ($mysql.HasExited) { break }
                Start-Sleep -Milliseconds 400
            }
            if (-not $ready) { throw '独立 MySQL 启动失败，请检查 instance/mysql.log。' }
        }
    }
}
$webArgs = @('-Djava.awt.headless=true', '-jar', $jar)
if ($Demo) { $webArgs += @('--spring.profiles.active=demo','--server.port=8086') }
& $runtime @webArgs
exit $LASTEXITCODE
