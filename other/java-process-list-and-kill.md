# 실행 중인 Java 프로세스 확인하고 전부 종료하기 (Windows)

Windows에서 지금 떠 있는 Java 관련 프로세스를 목록으로 보고, 필요하면 한꺼번에 종료하는 방법을 정리합니다.
명령은 모두 PowerShell 기준입니다.

---

## 1. Java 관련 프로세스 목록 보기

### 1.1 기본: 이름으로 찾기

```powershell
Get-Process java, javaw -ErrorAction SilentlyContinue | Select-Object Id, ProcessName, StartTime, Path
```

- `java.exe`: 콘솔이 있는 Java 프로세스 (서버, 빌드 도구 등)
- `javaw.exe`: 콘솔 창이 없는 Java 프로세스 (Eclipse 같은 GUI 프로그램)
- 하나도 없으면 아무것도 출력되지 않습니다.

### 1.2 자세히: 명령줄과 부모 프로세스까지 보기

```powershell
Get-CimInstance Win32_Process -Filter "Name='java.exe' or Name='javaw.exe'" | Select-Object ProcessId, ParentProcessId, CreationDate, ExecutablePath, CommandLine | Format-List
```

| 항목 | 의미 |
|---|---|
| `ProcessId` | 이 프로세스의 PID |
| `ParentProcessId` | 이 프로세스를 띄운 부모 프로세스의 PID |
| `ExecutablePath` | 실행된 `java.exe`의 전체 경로 (어느 JDK인지) |
| `CommandLine` | 실행 옵션과 메인 클래스 (무슨 프로그램인지) |

`CommandLine`을 보면 각 프로세스가 무엇인지 구분할 수 있습니다. 자주 보이는 예:

| CommandLine에 보이는 것 | 정체 |
|---|---|
| `org.gradle.launcher.daemon` | Gradle 데몬 |
| `org.codehaus.plexus.classworlds` | Maven 빌드 |
| `org.apache.catalina` / `tomcat` | Tomcat 서버 |
| `wrapper` / `hybris` / `platform` | SAP Commerce 서버 |
| `jdt.ls` / `redhat.java` | VS Code Java 확장의 언어 서버 |
| `-Dosgi` / `eclipse` | Eclipse |

### 1.3 JDK 도구로 보기

JDK의 `bin`이 PATH에 있으면 다음 명령으로 JVM 목록을 볼 수 있습니다.

```powershell
jps -lvm
```

- 왼쪽 숫자가 PID, 그 다음이 메인 클래스 또는 jar, 그 뒤가 JVM 옵션입니다.
- 다른 사용자로 실행된 프로세스(예: Windows 서비스)는 보이지 않을 수 있습니다. 그럴 때는 관리자 PowerShell에서 실행하거나 1.1, 1.2의 방법을 쓰세요.

### 1.4 어떤 포트를 쓰고 있는지 함께 보기

```powershell
$ids = (Get-Process java, javaw -ErrorAction SilentlyContinue).Id; Get-NetTCPConnection -State Listen | Where-Object { $ids -contains $_.OwningProcess } | Select-Object OwningProcess, LocalAddress, LocalPort | Sort-Object OwningProcess, LocalPort
```

Java 프로세스가 열어 둔 포트(예: 9001, 9002, 8080)를 PID별로 보여줍니다.

---

## 2. Java 프로세스 종료하기

> **종료하기 전에 확인할 것**
> - 강제 종료는 저장하지 않은 작업을 잃습니다. 에디터(Eclipse, IntelliJ 등)는 먼저 저장하고 닫으세요.
> - 서버는 가능하면 **정상 종료**(2.1)를 먼저 시도하세요. 강제 종료는 정상 종료가 안 될 때 씁니다.
> - 1장의 목록을 먼저 보고, 무엇이 종료되는지 확인한 다음 실행하세요.

### 2.1 정상 종료를 먼저 시도하기

| 대상 | 정상 종료 방법 |
|---|---|
| 콘솔에서 띄운 서버 | 그 콘솔 창에서 `Ctrl + C` |
| Gradle 데몬 | 프로젝트 폴더에서 `gradle --stop` (또는 `.\gradlew --stop`) |
| Windows 서비스로 떠 있는 서버 | `Stop-Service <서비스명>` (2.5 참고) |
| IDE | IDE를 메뉴에서 정상적으로 종료 |

### 2.2 PID를 지정해서 하나만 종료하기

```powershell
Stop-Process -Id 1234
```

`1234` 자리에 1장에서 확인한 PID를 넣습니다. 종료되지 않으면 `-Force`를 붙입니다.

```powershell
Stop-Process -Id 1234 -Force
```

### 2.3 Java 프로세스를 전부 종료하기

먼저 무엇이 종료될지 미리 봅니다. `-WhatIf`를 붙이면 실제로는 종료하지 않고 대상만 보여줍니다.

```powershell
Get-Process java, javaw -ErrorAction SilentlyContinue | Stop-Process -WhatIf
```

확인했으면 실제로 종료합니다.

```powershell
Get-Process java, javaw -ErrorAction SilentlyContinue | Stop-Process -Force
```

`taskkill`로도 같은 일을 할 수 있습니다. `/T`는 그 프로세스가 띄운 자식 프로세스까지 함께 종료합니다.

```powershell
taskkill /F /T /IM java.exe
```

```powershell
taskkill /F /T /IM javaw.exe
```

### 2.4 특정 종류만 골라서 종료하기 (IDE는 남기기 등)

`CommandLine`에 들어 있는 문자열로 골라서 종료합니다. 아래는 명령줄에 `hybris`가 들어 있는 Java 프로세스만 종료하는 예입니다.

```powershell
Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -match 'hybris' } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }
```

반대로, Eclipse(`javaw.exe`)와 VS Code 언어 서버(`jdt.ls`)는 남기고 나머지 `java.exe`를 종료하는 예입니다.

```powershell
Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -notmatch 'jdt\.ls' } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force }
```

`'hybris'`, `'jdt\.ls'` 부분을 1.2에서 확인한 문자열로 바꿔서 쓰세요. 처음에는 `ForEach-Object { ... }` 대신 `Select-Object ProcessId, CommandLine`으로 대상만 확인해 보는 것이 안전합니다.

### 2.5 종료해도 다시 살아나는 경우

Java 프로세스를 종료했는데 몇 초 뒤 다시 뜬다면, 다른 프로그램이 감시하면서 재시작하고 있는 것입니다.

**서비스 래퍼나 Windows 서비스인 경우**: 서비스를 먼저 멈춰야 합니다. Java 프로세스와 연결된 서비스를 찾습니다.

```powershell
Get-CimInstance Win32_Service | Where-Object { $_.State -eq 'Running' -and ($_.PathName -match 'java|wrapper|hybris|tomcat') } | Select-Object Name, DisplayName, ProcessId, PathName
```

찾은 서비스를 멈춥니다(관리자 PowerShell 필요).

```powershell
Stop-Service -Name <서비스명>
```

**부모 프로세스가 재시작하는 경우**: 부모 프로세스를 확인해서 그쪽을 먼저 종료합니다. 1.2의 `ParentProcessId`로 부모를 찾습니다.

```powershell
Get-CimInstance Win32_Process -Filter "ProcessId=5678" | Select-Object ProcessId, Name, CommandLine
```

`5678` 자리에 `ParentProcessId` 값을 넣습니다. 부모가 `wrapper.exe` 같은 감시 프로그램이면 그것을 먼저 종료하거나, 2.3의 `taskkill /T`처럼 부모부터 자식까지 함께 종료합니다.

### 2.6 "액세스가 거부되었습니다"가 나오는 경우

다른 사용자나 SYSTEM 계정으로 실행된 프로세스(주로 Windows 서비스)는 일반 PowerShell에서 종료할 수 없습니다. PowerShell을 **관리자 권한으로 실행**한 뒤 다시 시도하세요.

---

## 3. 종료됐는지 확인하기

```powershell
Get-Process java, javaw -ErrorAction SilentlyContinue
```

아무것도 출력되지 않으면 Java 프로세스가 모두 종료된 것입니다. 포트가 비었는지도 확인하려면(예: 9002):

```powershell
Get-NetTCPConnection -LocalPort 9002 -State Listen -ErrorAction SilentlyContinue
```

아무것도 출력되지 않으면 그 포트는 비어 있습니다.

---

## 4. 한눈에 보기

| 하고 싶은 일 | 명령 |
|---|---|
| 목록 (간단히) | `Get-Process java, javaw` |
| 목록 (명령줄 포함) | `Get-CimInstance Win32_Process -Filter "Name='java.exe' or Name='javaw.exe'"` |
| JVM 목록 | `jps -lvm` |
| 하나만 종료 | `Stop-Process -Id <PID> -Force` |
| 전부 종료 (미리보기) | `Get-Process java, javaw \| Stop-Process -WhatIf` |
| 전부 종료 | `Get-Process java, javaw \| Stop-Process -Force` |
| 자식까지 전부 종료 | `taskkill /F /T /IM java.exe` |
| 서비스 멈추기 | `Stop-Service -Name <서비스명>` |
