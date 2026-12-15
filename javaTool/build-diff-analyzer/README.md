# build-diff-analyzer

SAP Commerce 폴더 두 개(빌드 단계 **전**과 **후**)를 비교해서, 그 단계에서 **생성·갱신·삭제된 파일**을 CSV로 출력합니다.
`ant reinstall_addons`, `ant clean all`, `ant initialize` 같은 명령이 무엇을 만들고 지우는지 눈으로 보지 않고 확인하기 위한 도구입니다.

## 사용 절차 (예)

| 단계 | 할 일 | 비교 (`BEFORE_DIR` → `AFTER_DIR`) | `RESULT_NAME` |
|---|---|---|---|
| 1 | `base` 폴더에 SAP 표준 zip을 풀고, 리포지토리의 커스텀 소스를 그대로 둔다 | | |
| 2-1 | `after1`, `after2`, `after3` 폴더를 1과 같은 방법으로 만든다 | | |
| 2-2 | `after1/hybris/bin/platform`에서 `ant reinstall_addons` | `base` → `after1` | `reinstall_addons_result` |
| 2-3 | `after2`에서 `ant reinstall_addons` 후 `ant clean all` | `after1` → `after2` | `clean_all_result` |
| 2-4 | `after3`에서 `ant reinstall_addons`, `ant clean all` 후 `ant initialize` | `after2` → `after3` | `initialize_result` |

비교할 때마다 `Execute.java`의 EDIT HERE를 바꿔 실행하거나, 명령행 인자를 줍니다.

```powershell
.\run.cmd --before C:\work\base --after C:\work\after1 --name reinstall_addons_result
.\run.cmd --before C:\work\after1 --after C:\work\after2 --name clean_all_result
.\run.cmd --before C:\work\after2 --after C:\work\after3 --name initialize_result
```

### 폴더를 따로 만들어 비교할 때 주의할 점

- **갱신 판정은 내용으로 합니다.** 파일 크기가 다르거나, 크기가 같아도 SHA-256이 다르면 `MODIFIED`입니다. 폴더마다 따로 압축을 풀었으므로 수정 시각은 판정에 쓰지 않고 기록만 합니다(`summary.csv`의 `unchanged_files_with_different_modified_time`).
- **폴더 경로 차이도 `MODIFIED`로 나옵니다.** 빌드가 만드는 파일 중 절대 경로가 들어가는 것은 `after1`과 `after2`처럼 폴더 이름이 다르면 같은 결과라도 내용이 달라집니다.
- **실행할 때마다 달라지는 파일이 있습니다.** 로그, temp, 빌드 시각이 들어간 생성 파일, `ant initialize`가 쓰는 DB 파일 등입니다. 보고 싶지 않으면 `EXCLUDED_DIRS`(예: `log`, `temp`)로 뺍니다.
- 2-3의 결과(`after1` → `after2`)는 "`reinstall_addons` 후 상태에서 `clean all`이 바꾼 것"입니다. 2-4도 같습니다.

## 빌드 명령 실행 후 비교

실행하면 맨 처음에 **비교 전에 after 폴더에서 빌드 명령(.bat)을 실행할지** 묻습니다.

```text
Run a build command in the after folder before comparing?
  after folder: C:\work\after1
  Enter the .bat file to run (e.g. C:\work\clean_all.bat), or just press Enter to compare without running anything.
.bat file:
```

- **.bat 경로를 입력하면:** after 폴더에서 그 .bat를 실행하고, 끝나면 두 폴더를 비교합니다. 탐색기의 "경로로 복사"처럼 앞뒤에 `"`가 붙어 있어도 됩니다. 없는 파일이거나 .bat/.cmd가 아니면 다시 묻습니다.
- **그냥 Enter:** 지금까지처럼 비교만 합니다.
- 명령행에서는 `--build-bat <.bat>`(묻지 않고 실행) 또는 `--no-build`(묻지 않고 비교만)로 지정할 수 있습니다.

.bat는 이렇게 실행됩니다.

- 현재 폴더: after 폴더(`AFTER_DIR`)
- `%1`과 환경 변수 `BUILD_ROOT`, `EXECUTE_HYBRIS_ROOT`: after 폴더, 환경 변수 `BUILD_BEFORE_ROOT`: before 폴더
- 출력은 콘솔과 결과 폴더의 `build-output.log`에 함께 남습니다. 콘솔 입력도 연결되어 있어서, ant가 무언가를 물으면 답할 수 있습니다.
- **성공 판정:** 종료 코드가 0이고, 출력에 `BUILD FAILED`(ant의 실패 표시)가 없으면 성공입니다.
- **실패하면** `The build failed. Compare the folders anyway? [y/N]`라고 묻습니다. `y`이면 비교하고, 그 밖에는 비교하지 않고 `summary.csv`와 `build-output.log`만 남깁니다. 어느 쪽이든 종료 코드는 `1`입니다.

**팀의 템플릿 [otherTool/execute_template.bat](../../otherTool/execute_template.bat)을 그대로 쓸 수 있습니다.** 템플릿은 `EXECUTE_HYBRIS_ROOT`가 이미 설정되어 있으면 EDIT HERE의 값(`C:\hybris`)으로 덮어쓰지 않으므로, 이 도구에서 실행하면 after 폴더를 빌드합니다. `EXECUTE_COMMAND`만 명령에 맞게 바꾼 복사본(예: `clean_all.bat`, `initialize.bat`)을 만들어 두고 경로를 입력하면 됩니다. 템플릿 자체 로그(`EXECUTE_LOG_DIRECTORY`)도 그대로 남습니다. 템플릿은 혼자 실행하면 끝에서 키 입력을 기다리지만(pause), 이 도구는 환경 변수 `EXECUTE_NO_PAUSE`를 설정하므로 기다리지 않고 비교로 넘어갑니다.

> 템플릿을 혼자 실행할 때는 지금처럼 EDIT HERE의 `EXECUTE_HYBRIS_ROOT`가 쓰입니다. 다만 그 명령 프롬프트에 `EXECUTE_HYBRIS_ROOT`가 이미 설정되어 있으면 그 값이 쓰입니다.

직접 짤 때의 .bat 예 (commerce-workspace-setup으로 만든 root: `<root>/bin/platform`):

```bat
@echo off
cd /d "%~1\bin\platform" || exit /b 1
call .\setantenv.bat
call ant clean all
```

`ant reinstall_addons`나 `ant initialize`도 마지막 줄만 바꾸면 됩니다. 여러 명령을 이어서 실행해도 됩니다(예: `call ant reinstall_addons` 다음 줄에 `call ant clean all`). `setantenv.bat` 앞의 `.\`는 Windows 설정(`NoDefaultCurrentDirectoryInExePath`)에 따라 현재 폴더를 찾지 않는 경우에도 동작하게 하기 위한 것입니다.

## 동작

1. 두 폴더(또는 그 안의 `SCOPE` 하위 폴더)를 모두 훑어 상대 경로별 파일 목록을 만듭니다. 심볼릭 링크와 정션은 따라가지 않습니다(`problems.csv`에 `LINK`).
2. 상대 경로로 맞춰 봅니다.
   - 후에만 있으면 `CREATED`, 전에만 있으면 `DELETED`
   - 양쪽에 있고 크기가 다르면 `MODIFIED`
   - 크기가 같으면 SHA-256을 비교해 `MODIFIED` 또는 `UNCHANGED`. 읽지 못하면 `UNKNOWN`
3. 폴더도 같은 방법으로 생성·삭제를 봅니다(파일이 없는 폴더 포함).
4. `FIND_COPIES=true`이면 `CREATED` 파일마다 **전 폴더에서 내용이 같은 파일**을 찾습니다. 예를 들어 `reinstall_addons`가 addon의 `acceleratoraddon/web/src`를 storefront의 `web/addonsrc`로 복사한 경우, 복사본 행에 원본 경로가 나옵니다. 이름과 크기가 같은 파일만 해시로 비교합니다(크기 0인 파일은 제외, 후보는 최대 50개).
5. 파일마다 속한 **extension**을 정합니다. 가장 가까운 상위 폴더 중 `extensioninfo.xml`이 있는 폴더(후 폴더 우선)이고, 이름은 `<extension name="...">`의 값입니다.

## 실행

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java`의 EDIT HERE 블록을 고치고 `Run As > Java Application`으로 실행합니다. 인자를 하나라도 주면 EDIT HERE는 모두 무시됩니다.

| 설정 | 내용 |
|---|---|
| `BEFORE_DIR`, `AFTER_DIR` | 빌드 단계 전, 후 폴더 |
| `RESULT_NAME` | 본 결과 CSV 이름(`.csv` 생략). 예: `reinstall_addons_result` |
| `SCOPE` | 두 폴더 안에서 비교할 하위 폴더(예: `hybris`). `""`이면 전체 |
| `EXCLUDED_DIRS` | 이 이름의 폴더(대소문자 무시)는 양쪽 모두 들어가지 않음 |
| `INCLUDE_UNCHANGED` | `true`이면 `UNCHANGED` 파일도 본 결과 CSV에 출력 |
| `FIND_COPIES` | `true`이면 생성된 파일과 내용이 같은 파일을 전 폴더에서 찾음 |
| `THREADS` | 해시 계산 스레드 수. `0`이면 CPU 수 |
| `OUT_DIR` | 결과 상위 폴더(기본 `reports`) |

### 2. 명령행 인자로 실행

```powershell
.\run.cmd --before <dir> --after <dir> [--name <result name>] [--scope <sub folder>] [--exclude-dir <name>]... [--include-unchanged] [--no-copies] [--threads <n>] [--out <reports dir>] [--build-bat <.bat> | --no-build]
```

`--name`을 생략하면 `build_diff_result.csv`입니다. JVM 옵션(메모리 등)은 환경 변수 `BUILD_DIFF_ANALYZER_OPTS`로 줍니다(예: `-Xmx4g`).

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상 |
| `1` | 빌드 명령(.bat)이 실패함, 읽지 못한 파일·폴더가 있음(`problems.csv`), 또는 실행 오류 |
| `2` | 설정/인자 오류(폴더가 없음, 전과 후가 같은 폴더이거나 서로를 포함함 등) |

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더에 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

### `<RESULT_NAME>.csv` (본 결과)

바뀐 파일 하나당 한 행(상대 경로순). `INCLUDE_UNCHANGED=true`이면 바뀌지 않은 파일도 나옵니다.

| 열 | 내용 |
|---|---|
| `change` | `CREATED` / `MODIFIED` / `DELETED` / `UNCHANGED` / `UNKNOWN`(내용을 읽지 못함) |
| `relative_path`, `parent_dir`, `file_name`, `file_extension` | 비교 기준 폴더(`SCOPE` 포함)에서의 경로, 그 폴더, 파일 이름, 확장자(소문자) |
| `extension`, `extension_relative_dir` | 속한 extension 이름과 그 폴더. 어느 extension에도 속하지 않으면 비어 있음 |
| `path_in_extension` | extension 폴더 기준 경로(extension 밖이면 `relative_path`) |
| `area` | extension 안의 첫 폴더(`gensrc`, `classes`, `web`, `resources` 등, 바로 아래 파일은 `.`). extension 밖이면 앞의 두 폴더(예: `hybris/config`) |
| `before_size`, `after_size` | 크기(바이트). 없는 쪽은 비어 있음 |
| `before_modified`, `after_modified` | 수정 시각(참고용) |
| `before_sha256`, `after_sha256` | 계산한 경우에만(크기가 같은 파일, 복사본 찾기에 쓴 파일) |
| `same_content_in_before_count`, `same_content_in_before` | `CREATED` 파일과 내용이 같은 전 폴더 파일의 수와 경로(최대 5개, `;` 구분) |
| `before_path`, `after_path` | 실제 파일 경로 |
| `detail` | `UNKNOWN`의 이유 |

### 그 밖의 파일

| 파일 | 내용 |
|---|---|
| `extension-summary.csv` | (extension, `area`)마다 생성·갱신·삭제·변경 없음·`UNKNOWN` 파일 수와, 전 폴더에 같은 내용이 있는 생성 파일 수. 바뀐 파일이 있는 행만 |
| `directory-summary.csv` | 바뀐 폴더마다 한 행: 폴더 자체의 생성·삭제(`dir_change`), extension, **그 폴더 바로 아래** 파일의 생성·갱신·삭제·변경 없음·`UNKNOWN` 수 |
| `problems.csv` | 읽지 못한 파일·폴더(`READ_ERROR`), 따라가지 않은 링크(`LINK`), 일반 파일이 아닌 것(`OTHER`) |
| `build-output.log` | (빌드 명령을 실행했을 때) .bat의 출력 전체 |
| `summary.csv` | 비교한 폴더, 설정, 빌드 명령(`build_bat`, `build_status`, `build_exit_code`, `build_detail`, 시작·종료 시각, 걸린 시간, `build_log`)과 비교 여부(`compared`), 양쪽 파일·폴더 수, 변경 종류별 수, 수정 시각만 다른 파일 수, 복사본 수, 생성·삭제된 폴더 수, 해시한 파일 수, 제외한 폴더 수, 링크 수, 읽기 오류 수, 걸린 시간, `complete` |

## 한계

- 파일 목록을 메모리에 모두 올립니다. SAP Commerce 전체(수십만 파일)는 기본 메모리로 충분하지만, 부족하면 `BUILD_DIFF_ANALYZER_OPTS=-Xmx4g`처럼 늘립니다.
- 크기가 같은 파일은 양쪽 모두 끝까지 읽으므로, 큰 폴더는 시간이 걸립니다. 콘솔에 진행 상황을 출력합니다.
- 이름이 바뀐(이동한) 파일은 `DELETED`와 `CREATED` 두 행으로 나옵니다. 복사본 찾기는 같은 이름의 파일만 봅니다.
- Windows에서 대소문자만 다른 경로는 다른 파일로 봅니다.

## 테스트

```powershell
.\test.cmd
```

임시 폴더에 전·후 폴더를 만들어 확인합니다: 생성·삭제·크기가 다른 갱신·크기가 같고 내용이 다른 갱신·변경 없음(수정 시각만 다름), 폴더 생성·삭제(빈 폴더 포함), `extensioninfo.xml`로 extension 찾기, `web/addonsrc` 복사본의 원본 찾기, 제외 폴더, `SCOPE`, `INCLUDE_UNCHANGED`, 인자 오류, CSV 내용. 빌드 명령: 공백과 괄호가 든 경로의 .bat를 after 폴더에서 실행(현재 폴더, `%1`, `BUILD_ROOT`, `BUILD_BEFORE_ROOT`), 실행 결과 비교, 출력의 `BUILD FAILED` 감지, 종료 코드 실패, 실패 후 비교함/안 함, 입력 경로의 따옴표, `otherTool/execute_template.bat`(로그 폴더만 바꾼 복사본)이 `EXECUTE_HYBRIS_ROOT`로 after 폴더를 빌드하는지(가짜 `setantenv.bat`·`ant.bat`).

## 소스 구조

```text
src/execute/
└── Execute.java                 실행 클래스: EDIT HERE 설정, 인자 처리, 콘솔 요약
src/com/sapcommerce/builddiff/
├── BuildDiffAnalyzer.java       비교(크기, SHA-256), 복사본 찾기, extension 찾기
├── BuildStep.java               비교 전 빌드 명령(.bat) 실행, 출력 로그, 성공 판정
├── Snapshot.java                한 폴더의 파일·폴더 목록(링크는 따라가지 않음)
├── ReportWriter.java            결과 CSV 출력
└── Csv.java                     CSV 쓰기
test/com/sapcommerce/builddiff/
└── BuildDiffAnalyzerTest.java   JUnit 없이 실행하는 테스트
```
