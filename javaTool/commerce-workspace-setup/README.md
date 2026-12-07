# commerce-workspace-setup

SAP Commerce 작업 폴더를 같은 방법으로 만들어 주는 도구입니다. 여러 사람이 같은 순서·같은 결과로 폴더를 준비할 수 있게 합니다.

0. **시작 확인**: 아무것도 바꾸기 전에 7-Zip과 git이 실행되는지, **리포지토리에 접근할 수 있고 브랜치가 있는지**(`git ls-remote`) 확인합니다. 인증이 필요하면 이때 묻습니다. 실패하면 압축 해제 전에 멈추므로 오래 기다린 뒤 실패하는 일이 없습니다.
1. **본체 zip**의 `hybris/bin`을 7-Zip으로 풀어 `<root>/bin`을 만듭니다.
2. **확장 모듈 zip**(여러 개 가능)마다 `hybris/bin/modules` 아래의 모든 파일·폴더를 `<root>/bin/modules`에 병합합니다. 이미 있는 파일은 덮어쓰고 `overwritten-files.csv`에 남깁니다.
3. **리포지토리**의 지정 브랜치를 `<root>`에 가져옵니다. 1, 2에서 폴더가 이미 차 있어서 `git clone` 대신 아래 순서로 합니다.
   `git init` → `git remote add origin <url>` → `git fetch origin <branch>` → `git checkout -B <branch> --track origin/<branch>`
4. **local.properties 만들기**: `<root>/config/local-local.properties`의 이름을 `local.properties`로 바꿉니다. 리포지토리에서 가져온 `local.properties`가 이미 있으면 바꾼 파일로 대체하고 `overwritten-files.csv`에 남깁니다.
5. **local.properties에 설정 추가**: 그 파일 끝에 줄바꿈을 넣고 `LOCAL_PROPERTIES_LINES`의 줄들(기본값은 아래)을 추가합니다. 줄바꿈 방식은 파일에 맞춥니다(CRLF가 있으면 CRLF).
   ```properties
   initialpassword.admin=nimda
   cache.clear.enabled=false
   paid.api.access.username=username
   paid.api.access.password=password
   default.password.encoding=argon2
   system.setup.create.data.fail.on.error=false
   authserver.authorizationCode.absolute.redirect.uri.check=false
   ```
6. **basic-oauth.xml 대체**: `<root>/bin/custom/<OAUTH_EXTENSION>/web/webroot/WEB-INF/config/basic-oauth.xml`을 `BASIC_OAUTH_XML`로 지정한 파일로 대체합니다(복사. 원본 파일은 그대로).

4~6은 git 단계에 이어서 실행합니다(시작 메뉴 `1`, `2`에서 `GIT_URL=""`이면 건너뜀). 시작 메뉴 `3`을 고르면 4~6만 실행합니다. 이름을 바꾸므로 root에서 `git status`를 보면 `local-local.properties`가 삭제된 것으로 나옵니다.

### 시작 메뉴

root가 **비어 있지 않으면** 처음에 어디서부터 할지 묻습니다(root가 없거나 비어 있으면 묻지 않고 `1`). root 상태를 보고 알맞은 번호에 `<- suggested`를 붙입니다.

```text
[info] root: C:\work\base
[info]   zips extracted (bin/platform, bin/modules), git step not done
Where to start?
  1) from the beginning (extract zips, git, rename and file replacement)
  2) from the git step (extracted files kept), then rename and file replacement   <- suggested for this root
  3) from the rename and file replacement (local.properties, basic-oauth.xml)
  4) quit
Choose 1, 2, 3 or 4:
```

| 선택 | 동작 | 조건 |
|---|---|---|
| `1` 처음부터 | 0~6 전부. root가 비어 있지 않으면 `Delete everything in the root and start over? [y/N]`로 한 번 더 확인한 뒤 root 안의 **모든 파일·폴더를 지움**(root 폴더 자체는 남김. `y`가 아니면 종료). `ALLOW_EXISTING_ROOT=true`이면 지우지 않고 그 위에 풂 | zip이 있어야 함 |
| `2` git 작업부터 | 압축 해제한 파일은 그대로 두고 3~6. 이전 실행이 남긴 `.git`(git 단계 도중 실패한 것)과 임시 폴더는 지우고 다시 만듦 | `GIT_URL` 지정, root에 `bin/platform`·`bin/modules`가 있고 체크아웃 전 |
| `3` 리네임 및 파일 대체부터 | 4~6만(7-Zip, git은 쓰지 않음). 이미 이름을 바꾸고 줄을 추가한 root(`local-local.properties`가 없고 `local.properties`에 줄이 다 있음)는 4, 5를 건너뛰고 6만 함. 그래서 6이 실패한 뒤 경로를 고쳐 `3`으로 다시 실행할 수 있음 | root가 비어 있지 않음 |
| `4` 종료 | 아무것도 바꾸지 않고 종료(종료 코드 `3`) | |

- 조건에 맞지 않으면 아무것도 바꾸지 않고 설정 오류(종료 코드 `2`)로 끝나며, 어떤 번호를 고르면 되는지 표시합니다.
- 1~4가 아닌 값을 입력하면 다시 묻습니다(5번까지). 입력이 없으면(입력 끝) `4`로 봅니다.
- 묻지 않게 하려면 `START_FROM`(또는 `--start-from`)에 `1`~`4`를 지정합니다. 단 `1`로 root를 지울 때의 확인(`y/N`)은 지정해도 묻습니다.
- `DRY_RUN=true`이면 고른 뒤 지울 것과 실행할 명령만 출력합니다(지우기 확인도 묻지 않음).

결과 예:

```text
<root>/
├── .git/                 3. 리포지토리
├── bin/                  1. 본체 zip의 hybris/bin
│   ├── platform/
│   ├── modules/          1. 본체의 modules + 2. 확장 모듈 zip들의 modules
│   └── custom/           3. 리포지토리 (리포지토리에 bin/custom 이 있는 경우)
└── config/               3. 리포지토리 (리포지토리에 config 가 있는 경우)
```

> 리포지토리는 `<root>` 바로 아래에 그대로 놓입니다. 리포지토리 최상위가 `bin/`, `config/`가 아니라 `hybris/`나 `core-customize/` 같은 폴더로 시작하면, 그 폴더째로 `<root>` 아래에 생깁니다.

## build-diff-analyzer와 함께 쓰기

빌드 전후 비교용 폴더(`base`, `after1`, `after2`, `after3`)를 이 도구로 같은 설정(`ROOT_DIR`만 바꿔서)으로 만들고, 각 폴더에서 ant 명령을 실행한 뒤 [build-diff-analyzer](../build-diff-analyzer/README.md)로 비교합니다.

## 실행

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java`의 EDIT HERE 블록을 고치고 `Run As > Java Application`으로 실행합니다. 인자를 하나라도 주면 EDIT HERE는 모두 무시됩니다.

| 설정 | 내용 |
|---|---|
| `ROOT_DIR` | 0. 압축을 풀 폴더. 없으면 만듭니다. 비어 있지 않으면 시작 메뉴가 나옵니다 |
| `START_FROM` | 시작 위치. `""`: 시작 메뉴로 물어봄(기본), `"1"` 처음부터, `"2"` git 작업부터, `"3"` 리네임 및 파일 대체부터, `"4"` 종료 |
| `PLATFORM_ZIP` | 1. 본체 zip과 그 안의 bin 폴더를 이어서 씁니다. 예: `C:/download/CXCOMM201100P_0-70005693.ZIP/hybris/bin` |
| `MODULE_ZIPS` | 2. 확장 모듈 zip과 그 안의 bin 폴더(여러 개). 예: `C:/download/CXCOMINTPK_xxx.ZIP/hybris/bin`. 이 bin 아래의 `modules`가 병합됩니다. 순서대로 병합하므로 같은 파일은 뒤의 zip이 이깁니다 |
| `GIT_URL`, `GIT_BRANCH` | 3. 리포지토리 주소와 브랜치. `GIT_URL=""`이면 git 단계를 건너뜁니다 |
| `GIT_DEPTH` | `0`: 이력 전체. `1` 이상: 최근 N개 커밋만 가져옴(빠름) |
| `LOCAL_PROPERTIES_LINES` | 5. `local.properties` 끝에 추가할 줄. `{}`이면 추가하지 않음(이름 바꾸기만) |
| `OAUTH_EXTENSION` | 6. `bin/custom` 아래 확장 경로. 예: `myproject/myprojectoauth2` → `<root>/bin/custom/myproject/myprojectoauth2/web/webroot/WEB-INF/config/basic-oauth.xml`. 그 `config` 폴더가 없으면 실패 |
| `BASIC_OAUTH_XML` | 6. 대체할 `basic-oauth.xml` 파일. 시작할 때 있는지 확인합니다. `OAUTH_EXTENSION`과 둘 다 `""`이면 6을 건너뜀(하나만 지정하면 설정 오류) |
| `SEVEN_ZIP` | 7-Zip 실행 파일(기본 `C:/Program Files/7-Zip/7z.exe`). 없으면 `C:/Program Files (x86)/7-Zip/7z.exe`, PATH의 `7z` 순으로 찾음 |
| `GIT` | git 실행 파일(기본 `git`: PATH에서 찾음). PATH에 없으면 `C:/Program Files/Git/cmd/git.exe` 등 일반적인 설치 위치에서 찾음. 그래도 없으면 `where git`으로 확인한 전체 경로를 지정 |
| `ALLOW_EXISTING_ROOT` | 시작 메뉴 `1`인데 root가 비어 있지 않을 때. `false`: 확인 후 root 안을 지움(기본), `true`: 지우지 않고 그 위에 풂 |
| `DRY_RUN` | `true`이면 설정을 확인하고 실행할 명령만 출력(아무것도 바꾸지 않음. 시작 확인(7-Zip, git, 리포지토리·브랜치)은 실행) |
| `GIT_CREDENTIAL_CSV` | (선택) 팀의 크레덴셜 CSV 경로. `""`이면 git 기본 인증. 아래 "리포지토리 인증" 참고 |
| `GIT_CREDENTIAL_USER_COLUMN`, `GIT_CREDENTIAL_PASSWORD_COLUMN` | CSV의 아이디 열, 비밀번호 열 이름(기본 `User Name`, `Password`. 대소문자 무시) |
| `GIT_CREDENTIAL_USER` | CSV에 행이 여러 개일 때 쓸 아이디. `""`이면 CSV의 데이터 행이 하나여야 함 |
| `OUT_DIR` | 결과 상위 폴더(기본 `reports`) |

zip 경로는 `.zip`(대소문자 무관)까지가 zip 파일, 그 뒤가 zip 안의 폴더입니다. `\`와 `/` 모두 쓸 수 있습니다.

### 2. 명령행 인자로 실행

```powershell
.\run.cmd --root C:\work\base --platform-zip C:\download\CXCOMM.ZIP\hybris\bin --module-zip C:\download\CXCOMINTPK.ZIP\hybris\bin --git-url https://github.com/xxx/yyy.git --branch develop
```

| 인자 | 설정 |
|---|---|
| `--root <dir>` (필수) | `ROOT_DIR` |
| `--platform-zip <zip>/hybris/bin` (필수) | `PLATFORM_ZIP` |
| `--module-zip <zip>/hybris/bin` (여러 번) | `MODULE_ZIPS` |
| `--git-url <url>`, `--branch <name>` | `GIT_URL`, `GIT_BRANCH` |
| `--depth <n>` | `GIT_DEPTH` |
| `--7zip <7z.exe>`, `--git <git>` | `SEVEN_ZIP`, `GIT` |
| `--allow-existing-root`, `--dry-run` | `ALLOW_EXISTING_ROOT`, `DRY_RUN` |
| `--start-from 1|2|3|4` | `START_FROM` |
| `--git-credential-csv <csv>` | `GIT_CREDENTIAL_CSV` |
| `--git-user-column <name>`, `--git-password-column <name>`, `--git-credential-user <user>` | `GIT_CREDENTIAL_USER_COLUMN`, `GIT_CREDENTIAL_PASSWORD_COLUMN`, `GIT_CREDENTIAL_USER` |
| `--local-property <key=value>` (여러 번) | `LOCAL_PROPERTIES_LINES`. 지정하면 기본값 대신 이 줄들만 추가. 지정하지 않으면 기본값 |
| `--no-local-properties` | `LOCAL_PROPERTIES_LINES = {}` |
| `--oauth-extension <path>`, `--basic-oauth-xml <file>` | `OAUTH_EXTENSION`, `BASIC_OAUTH_XML` |
| `--out <dir>` | `OUT_DIR` |

### 처음 쓸 때 권장

0. 리포지토리가 사내망에만 열려 있으면 **VPN에 먼저 접속**합니다.
1. `DRY_RUN=true`로 한 번 실행해서 경로와 명령을 확인합니다(7-Zip, git이 실행되는지, 리포지토리 접근과 브랜치도 확인).
2. `DRY_RUN=false`로 실행합니다.

### 리포지토리 인증

두 가지 방법이 있습니다.

**A. 팀의 크레덴셜 CSV를 읽기 (`GIT_CREDENTIAL_CSV`)**

AWS CodeCommit의 "HTTPS Git 자격 증명"처럼 아이디·비밀번호를 CSV로 보관하는 경우입니다. IAM 콘솔에서 내려받은 CSV(`User Name`, `Password` 열)는 그대로 쓸 수 있고, 열 이름이 다르면 `GIT_CREDENTIAL_USER_COLUMN`, `GIT_CREDENTIAL_PASSWORD_COLUMN`으로 지정합니다.

```text
User Name,Password
hj-at-123456789012,xxxxxxxxxxxxxxxxxxxx
```

- 실행 처음에 CSV를 읽어 확인합니다(파일·열·행이 없거나 값이 비어 있으면 아무것도 바꾸지 않고 종료 코드 `2`). 행이 여러 개면 `GIT_CREDENTIAL_USER`로 쓸 아이디를 지정합니다.
- UTF-8(BOM 유무 무관)과, Excel로 저장한 시스템 인코딩 CSV를 읽습니다.
- 아이디·비밀번호는 **`git fetch`를 실행하는 동안 그 git 프로세스의 환경 변수로만** 넘깁니다. 임시 크레덴셜 헬퍼 스크립트(값은 들어 있지 않음)가 git의 질문에 그 값으로 답하고, 실행이 끝나면 지웁니다.
- 이때는 PC에 설정된 다른 크레덴셜 헬퍼(Git Credential Manager 등)를 쓰지 않고 입력 창도 띄우지 않습니다. 아이디·비밀번호가 틀리면 바로 `git fetch` 실패로 끝납니다.
- 값은 콘솔, 실행 명령, `steps.csv`, `summary.csv`(CSV 경로만 남음), `<root>/.git/config`, Windows 자격 증명 관리자 **어디에도 저장되지 않습니다.**
- 그래서 설정이 끝난 root에서 나중에 `git pull` 등을 할 때는 다시 인증이 필요합니다(Git Credential Manager가 물어봄).
- **CSV는 이 리포지토리나 root 안에 두지 마십시오.** 실수로 커밋되지 않도록 개인 폴더 등에 둡니다.

**B. git 기본 인증 (`GIT_CREDENTIAL_CSV=""`)**

- git의 인증 방식(Git Credential Manager, SSH 키 등)을 그대로 씁니다. 처음이면 로그인 창이 뜰 수 있습니다.
- 인증이 필요하면 시작 확인(`check repository`) 때 묻습니다. 미리 `git ls-remote <리포지토리 URL>`을 한 번 실행해 인증을 저장해 두면 툴 실행 중에는 묻지 않습니다.

어느 쪽이든 **URL에 비밀번호나 토큰을 넣지 마십시오.** 넣더라도 콘솔과 결과 파일에는 `https://***@...`로 가려서 남기지만, `<root>/.git/config`에는 그대로 저장됩니다.

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상(또는 dry run 완료) |
| `1` | 도중 단계 실패(`steps.csv`), 또는 실행 오류 |
| `2` | 설정/인자 오류: zip이 없음, 시작 메뉴의 번호가 root 상태와 맞지 않음, root가 이미 git 리포지토리(`ALLOW_EXISTING_ROOT`), URL과 브랜치 중 하나만 지정 등. 이때는 아무것도 바꾸지 않습니다 |
| `3` | 시작 메뉴에서 `4`(종료)를 고르거나 root 지우기 확인에 `y`가 아님. 아무것도 바꾸지 않습니다 |

### 실패했을 때

실패한 단계에서 멈추고, 그때까지 만든 파일은 남깁니다(압축 해제용 임시 폴더 `<root>/.workspace-setup-staging` 포함). 원인을 고친 뒤 다시 실행하고 시작 메뉴에서 이어서 할 곳을 고르십시오: 압축 해제까지 됐으면 `2`, git 단계까지 됐으면 `3`, 그 밖에는 `1`.

자주 있는 원인:
- `git not found on the PATH`: git이 설치되지 않았거나 일반적인 위치에 없음. 명령 프롬프트에서 `where git`으로 경로를 확인해 `GIT`에 전체 경로를 지정. git을 Eclipse를 켠 뒤에 설치했다면 Eclipse를 다시 시작
- `folder hybris/bin not found in ...`: zip 안의 폴더 경로가 다름. 7-Zip으로 zip을 열어 실제 경로를 확인
- `check repository` 실패(`branch '...' not found in the repository`): 브랜치 이름이 틀림
- `check repository` 실패(`cannot read the repository ...`): 먼저 **사내 VPN에 접속했는지** 확인(CodeCommit 등은 VPN 없이 접속할 수 없는 경우가 있음). 그다음 URL, 인증(크레덴셜 CSV의 값 포함), 네트워크·프록시. 콘솔의 git 메시지(`fatal: ...`)를 확인
- `git fetch` 실패: 시작 확인 뒤에 접근 권한이나 네트워크가 바뀐 경우
- `rename local-local.properties` 실패(`not found`): 그 브랜치에 `config/local-local.properties`가 없음. `local.properties`는 있는데 줄이 없다고 나오면 `git checkout -- config/local-local.properties`로 되돌린 뒤 `3`
- `replace basic-oauth.xml` 실패(`folder not found`): `OAUTH_EXTENSION`이 틀림. 클론된 `<root>/bin/custom` 아래에서 `web/webroot/WEB-INF/config`가 있는 확장 경로를 확인
- `git checkout` 실패(`would be overwritten by checkout`): 리포지토리의 파일이 zip에서 푼 파일과 같은 경로에 있음. 이 경우 리포지토리 쪽 파일이 덮어쓰지 않도록 git이 멈춘 것이므로, 어떤 파일인지 메시지를 보고 판단

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더에 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

| 파일 | 내용 |
|---|---|
| `steps.csv` | 실행한 단계마다 한 행: 단계, 상태(`DONE` / `FAILED` / `SKIPPED` / `DRY_RUN`), 종료 코드, 걸린 시간, 상세(옮긴 파일 수 등), 실행한 명령 |
| `overwritten-files.csv` | 이미 있던 파일을 덮어쓴 경우: 덮어쓴 쪽(`source`: 확장 모듈 zip, `config/local-local.properties`, 지정한 `basic-oauth.xml`), root 기준 경로 |
| `summary.csv` | root, zip들, 리포지토리(가림 처리), 브랜치, 크레덴셜 CSV 경로(값은 남기지 않음), local.properties에 추가한 줄, `OAUTH_EXTENSION`, `BASIC_OAUTH_XML`, 시작 메뉴에서 고른 값(`start_from`), 옮긴 파일 수, 덮어쓴 파일 수, 걸린 시간, `complete` |

## 동작 상세

- zip은 `7z x <zip> -o<임시 폴더> <zip 안의 폴더> -y`로 root 안의 임시 폴더(`.workspace-setup-staging`)에 풀고, 같은 드라이브 안에서 옮깁니다(이름 바꾸기라서 빠름). 7-Zip 종료 코드가 0이 아니면(경고 포함) 실패로 봅니다.
- 본체 bin은 `<root>/bin`이 없으면 폴더째 옮기고, 있으면(`ALLOW_EXISTING_ROOT`) 파일 단위로 병합합니다.
- 확장 모듈은 `<zip 안의 폴더>/modules`만 풉니다. zip 안에 그 폴더가 없으면 실패입니다.
- 임시 폴더는 성공하면 지웁니다.

## 테스트

```powershell
.\test.cmd
```

임시 폴더에 zip과 git 리포지토리를 만들고, **실제 7-Zip과 git**으로 확인합니다: zip 경로 해석, URL 가림, 본체 bin만 풀기, 여러 확장 모듈의 modules 병합과 덮어쓴 파일 기록, 차 있는 root에 git 브랜치 체크아웃(얕은 이력), dry run, 설정 오류, modules가 없는 zip과 없는 브랜치의 실패 처리, root 상태 판별과 시작 메뉴(1: 지우기 확인 후 처음부터·`n`이면 종료, 2: 반쯤 만든 `.git`을 지우고 git 단계부터, 3: 리네임 및 파일 대체부터·다시 실행, 4: 종료, 잘못된 입력, 입력 없음, 설정으로 지정, 상태와 맞지 않는 번호, dry run), 크레덴셜 CSV 읽기(BOM, 열 이름, 여러 행, 시스템 인코딩, 오류)와 시작 시 리포지토리·브랜치 확인(없는 브랜치, 없는 리포지토리, dry run에서도 확인, 압축 해제 전에 멈춤), 크레덴셜 헬퍼가 특수문자가 든 비밀번호를 git에 그대로 넘기는지(`git credential fill`), 값이 어디에도 저장되지 않는지, `local-local.properties` 이름 변경(기존 `local.properties` 대체)과 줄 추가(CRLF, 끝에 줄바꿈이 없는 파일), `basic-oauth.xml` 대체, 추가할 줄이 없을 때·리포지토리가 없을 때·dry run·틀린 확장 경로·설정 오류(둘 중 하나만 지정, 없는 파일, `..` 경로). 실제 HTTPS 서버 인증은 테스트하지 않습니다. 7-Zip이 기본 경로에 없으면 환경 변수 `SEVEN_ZIP`으로 지정합니다(없으면 7-Zip이 필요한 테스트는 건너뜀).

## 소스 구조

```text
src/execute/
└── Execute.java                 실행 클래스: EDIT HERE 설정, 인자 처리, 콘솔 요약
src/com/sapcommerce/setup/
├── WorkspaceSetup.java          단계 실행(7-Zip, 옮기기·병합, git)
├── ZipSource.java               "<zip>/hybris/bin" 해석
├── GitCredential.java           크레덴셜 CSV 읽기(값은 출력하지 않음)
├── Tools.java                   git·7-Zip 실행 파일 찾기(PATH, 일반적인 설치 위치)
├── ReportWriter.java            결과 CSV 출력
└── Csv.java                     CSV 쓰기
test/com/sapcommerce/setup/
└── WorkspaceSetupTest.java      JUnit 없이 실행하는 테스트
```
