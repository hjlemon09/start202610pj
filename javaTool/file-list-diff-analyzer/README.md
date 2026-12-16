# file-list-diff-analyzer

[file-list-analyzer](../file-list-analyzer/README.md)로 만든 **리포트 두 개**(빌드 단계 **전**과 **후**)를 비교해서, 그 단계에서 **생성·갱신·삭제된 파일과 폴더**를 CSV로 출력합니다.

- **폴더를 다시 읽지 않고 리포트만 읽습니다.** 그래서 같은 폴더에서 그대로 빌드해도 되고(폴더를 복사할 필요 없음), 리포트를 남겨 두면 나중에 몇 번이든 다시 비교할 수 있습니다.
- 폴더 두 개를 직접 비교하려면 [build-diff-analyzer](../build-diff-analyzer/README.md)를 씁니다. 판정 규칙과 결과 CSV의 열은 그 도구와 맞췄습니다.
- Java 21, 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.
- 설계는 [DESIGN.md](DESIGN.md)에 있습니다.

## 사용 절차 (예)

| 단계 | 할 일 | 만들어지는 것 |
|---|---|---|
| 1 | file-list-analyzer로 빌드 전 리포트를 만든다 | `reports/20261216_100000_aaaa` |
| 2 | 같은 폴더에서 빌드한다(예: `ant clean all`) | |
| 3 | file-list-analyzer로 빌드 후 리포트를 만든다(1과 같은 옵션) | `reports/20261216_103000_bbbb` |
| 4 | 이 도구로 두 리포트를 비교한다 | 비교 결과 |

1, 3 (file-list-analyzer 폴더에서):

```powershell
.\run.cmd --root C:\hybris\hybris --hash --dirs --exclude-dir log --exclude-dir temp
```

4 (이 폴더에서):

```powershell
.\run.cmd --before ..\file-list-analyzer\reports\20261216_100000_aaaa --after ..\file-list-analyzer\reports\20261216_103000_bbbb --name clean_all_result
```

**리포트는 `--hash --dirs`로 만듭니다.** 해시가 없으면 크기가 같고 내용만 바뀐 파일을 구분하지 못하고, 폴더 목록이 없으면 빈 폴더의 생성·삭제를 알 수 없습니다. 이 옵션이 없는 리포트도 비교할 수 있지만 판정 기준이 낮아지고 경고가 나옵니다(아래 "판정").

여러 단계를 이어서 볼 때는 단계마다 리포트를 하나씩 만들고 이웃한 리포트끼리 비교합니다. 예를 들어 R0(빌드 전), R1(`ant reinstall_addons` 후), R2(`ant clean all` 후)를 만들면 R0→R1, R1→R2가 단계별 변화, R0→R2가 전체 변화입니다.

## 판정

`relative_path`(`\`는 `/`로 바꿔서)로 두 리포트의 행을 맞춥니다.

| change | 조건 |
|---|---|
| `CREATED` | 후 리포트에만 있음 |
| `DELETED` | 전 리포트에만 있음 |
| `MODIFIED` | 양쪽에 있고 크기가 다름. 크기가 같으면 아래 기준(`basis`)으로 다름 |
| `UNCHANGED` | 양쪽에 있고 같음 |
| `UNKNOWN` | 한쪽 리포트에 해시가 비어 있어(그 리포트를 만들 때 파일을 읽지 못함) 판정할 수 없음 |

크기가 같은 파일의 판정 기준 `basis`는 두 리포트로 정해집니다.

| basis | 언제 | 같다고 보는 조건 |
|---|---|---|
| `sha256` | 두 리포트 모두 `--hash`로 만듦 | SHA-256이 같음 |
| `size-time` | 해시가 없는 리포트가 있고, 두 리포트의 루트 폴더가 같음 | 수정 시각이 같음(`last_modified_ms`가 없는 예전 리포트는 초 단위) |
| `size` | 해시가 없는 리포트가 있고, 루트 폴더가 다름(따로 압축을 푼 폴더 등) | 크기가 같음. 크기가 같고 내용이 바뀐 파일은 `UNCHANGED`로 나옴 |

**`rewritten` 열:** 두 리포트의 루트 폴더가 같고 `UNCHANGED`인데 수정 시각이 다르면 `true`입니다. **내용은 같은데 빌드가 다시 쓴 파일**입니다(예: 다시 생성했지만 결과가 같은 `gensrc`의 파일). 루트 폴더가 다르면 수정 시각은 의미가 없으므로 항상 `false`입니다.

폴더는 두 리포트 모두 `dirs.csv`가 있을 때만, 한쪽에만 있으면 `CREATED` / `DELETED`로 판정합니다.

### 비교 전에 확인하는 것

| 확인 | 맞지 않으면 |
|---|---|
| 두 리포트에 `files.csv`와 `relative_path`, `size` 열이 있음 | 오류(종료 코드 `2`) |
| 전과 후가 같은 리포트가 아님 | 오류(종료 코드 `2`) |
| 두 리포트에 `summary.csv`가 있음 | 경고. 루트·설정·완전성을 알 수 없음 |
| 두 리포트 모두 `complete=true` | 경고. 결과는 내되 종료 코드 `1` |
| 두 리포트의 루트 폴더가 같음 | 경고만(다른 폴더끼리도 비교할 수 있음) |
| 두 리포트의 제외 폴더(`excluded_dirs`)가 같음 | 경고. 한쪽에서만 뺀 폴더 아래의 파일은 생성·삭제처럼 보이므로, 이 도구의 `--exclude-dir`로도 빼면 경고가 사라짐 |
| 두 리포트 모두 해시가 있음 | 경고. `basis`가 `size-time` 또는 `size`가 됨 |
| 두 리포트 모두 폴더 목록이 있음 | 경고. 폴더는 판정하지 않음 |
| 전 리포트가 후 리포트보다 먼저 만들어짐(`created_at`) | 경고만(전과 후를 바꿔 준 것은 아닌지) |

경고는 콘솔과 `summary.csv`의 `warnings`에 나옵니다.

### extension 붙이기

파일마다 속한 **extension**은 리포트만으로 정합니다. 두 리포트에 있는 `extensioninfo.xml` 중 가장 가까운 상위 폴더의 것(후 리포트 우선)이 그 파일의 extension 폴더입니다.

- extension 이름은 기본으로 **폴더 이름**입니다. 대부분 `<extension name="...">`과 같습니다.
- `HYBRIS_ROOT`(`--hybris-root`)에 리포트를 만든 실제 폴더(리포트의 `root`)를 주면 그 폴더의 `extensioninfo.xml`에서 이름을 읽습니다. 파일이 없으면(이미 지워진 extension 등) 폴더 이름을 씁니다.
- `area`는 extension 안의 첫 폴더(`gensrc`, `classes`, `web`, `resources` 등, 바로 아래 파일은 `.`)입니다. extension 밖이면 앞의 두 폴더(예: `hybris/config`)입니다.

### 복사본의 원본 찾기

`FIND_COPIES=true`(기본)이면 `CREATED` 파일마다 **SHA-256이 같은 전 리포트의 파일**을 찾습니다. 예를 들어 `reinstall_addons`가 addon의 `acceleratoraddon/web/src`를 storefront의 `web/addonsrc`로 복사한 경우, 복사본 행에 원본 경로가 나옵니다. 파일을 다시 읽지 않고 해시로 찾으므로 이름이 달라도 찾습니다. 경로는 이름이 같은 것을 앞에 두고 최대 5개만 적고, 개수 열에는 전체 수를 적습니다. 크기가 0인 파일은 찾지 않습니다(빈 파일은 모두 해시가 같으므로).

## 실행

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java`의 EDIT HERE 블록을 고치고 `Run As > Java Application`으로 실행합니다. 인자를 하나라도 주면 EDIT HERE는 모두 무시됩니다. JRE System Library는 JavaSE-21이어야 합니다.

| 설정 | 내용 |
|---|---|
| `BEFORE_REPORT`, `AFTER_REPORT` | 빌드 전, 후 리포트. file-list-analyzer의 결과 폴더(`reports/yyyyMMdd_...`) 또는 그 안의 `files.csv`. 둘 중 하나라도 비어 있으면 실행하지 않음(종료 코드 2) |
| `RESULT_NAME` | 본 결과 CSV 이름(`.csv` 생략). 기본 `report_diff_result` |
| `SCOPE` | 리포트 안에서 비교할 하위 폴더(예: `bin/custom`, 대소문자 무시). `""`이면 전체 |
| `EXCLUDED_DIRS` | 이 이름의 폴더(대소문자 무시) 아래는 양쪽 리포트에서 모두 뺌 |
| `INCLUDE_UNCHANGED` | `true`이면 `UNCHANGED` 파일도 본 결과 CSV에 출력 |
| `FIND_COPIES` | `true`이면 생성된 파일과 SHA-256이 같은 파일을 전 리포트에서 찾음 |
| `HYBRIS_ROOT` | (선택) 리포트를 만든 실제 폴더. extension 이름을 `extensioninfo.xml`에서 읽을 때 씀 |
| `OUT_DIR` | 결과 상위 폴더(기본 `reports`) |

### 2. 명령행 인자로 실행

```powershell
.\run.cmd [--before] <report> [--after] <report> [--name <result name>] [--scope <sub folder>] [--exclude-dir <name>]... [--include-unchanged] [--no-copies] [--hybris-root <folder>] [--out <reports dir>]
```

리포트는 `--before`/`--after` 없이 순서대로 줘도 됩니다. JVM 옵션(메모리 등)은 환경 변수 `FILE_LIST_DIFF_ANALYZER_OPTS`로 줍니다(예: `-Xmx4g`).

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상(차이가 있어도 `0`) |
| `1` | 비교가 완전하지 않음(리포트 중 하나가 `complete=false`, 리포트에 잘못된 행이나 같은 경로가 두 번 있음, `UNKNOWN`이 있음), 또는 실행 오류 |
| `2` | 설정/인자 오류(리포트가 없음, 필요한 열이 없음, 전과 후가 같은 리포트, `HYBRIS_ROOT` 폴더가 없음 등) |

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더에 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

### `<RESULT_NAME>.csv` (본 결과)

바뀐 파일 하나당 한 행(상대 경로순). `INCLUDE_UNCHANGED=true`이면 바뀌지 않은 파일도 나옵니다.

| 열 | 내용 |
|---|---|
| `change` | `CREATED` / `MODIFIED` / `DELETED` / `UNCHANGED` / `UNKNOWN` |
| `relative_path`, `parent_dir`, `file_name`, `file_extension` | 리포트 루트(`SCOPE` 포함) 기준 경로, 그 폴더, 파일 이름, 확장자(소문자) |
| `extension`, `extension_relative_dir` | 속한 extension 이름과 그 폴더. 어느 extension에도 속하지 않으면 비어 있음 |
| `path_in_extension`, `area` | extension 폴더 기준 경로와 첫 폴더 |
| `before_size`, `after_size`, `size_diff` | 크기(바이트)와 `after - before`. 없는 쪽은 비어 있음(차이는 0으로 계산) |
| `before_modified`, `after_modified` | 리포트의 수정 시각 |
| `rewritten` | 내용은 같고 수정 시각만 다름(위 "판정") |
| `before_sha256`, `after_sha256` | 리포트의 해시 |
| `same_content_in_before_count`, `same_content_in_before` | `CREATED` 파일과 해시가 같은 전 리포트 파일의 수와 경로(최대 5개, `;` 구분) |
| `before_path`, `after_path` | 리포트에 적힌 절대 경로(리포트를 만든 시점의 것) |
| `detail` | `UNKNOWN`의 이유 |

### 그 밖의 파일

| 파일 | 내용 |
|---|---|
| `extension-summary.csv` | (extension, `area`)마다 생성·갱신·삭제·변경 없음·`UNKNOWN` 파일 수, 전 리포트에 같은 내용이 있는 생성 파일 수, `rewritten` 파일 수, 크기 증감. 바뀌었거나 다시 쓴 파일이 있는 행만 |
| `directory-summary.csv` | 바뀐 폴더마다 한 행: 폴더 자체의 생성·삭제(`dir_change`), extension, **그 폴더 바로 아래** 파일의 변경 종류별 수와 `rewritten` 수 |
| `problems.csv` | 두 리포트의 `errors.csv`를 합친 것(`side`로 구분, 링크는 `LINK`)과, 리포트를 읽으며 찾은 문제(`BAD_ROW`: 크기가 숫자가 아닌 행 등, `DUPLICATE_PATH`: 같은 경로가 두 번 나온 행) |
| `summary.csv` | 두 리포트의 경로·루트·만든 시각·해시 여부·완전성, 설정, 제외 폴더 차이, `basis`, `same_root`, `compare_dirs`, 경고, 양쪽 파일·폴더 수, 범위 밖이나 제외 폴더로 뺀 행 수, 변경 종류별 수, `rewritten` 수, 복사본 수, 폴더 생성·삭제 수, 양쪽 전체 크기, 문제 수, 걸린 시간, `complete` |

## 한계

- 두 리포트의 행을 모두 메모리에 올립니다. SAP Commerce 전체(수십만 행)는 기본 메모리로 충분하지만, 부족하면 `FILE_LIST_DIFF_ANALYZER_OPTS=-Xmx4g`처럼 늘립니다.
- 이름이 바뀐(이동한) 파일은 `DELETED`와 `CREATED` 두 행으로 나옵니다. 해시가 있으면 `CREATED` 행의 `same_content_in_before`에 옛 경로가 나옵니다.
- 경로는 대소문자를 구분해서 맞춥니다(`SCOPE`와 제외 폴더 이름은 대소문자 무시).
- 리포트는 만든 시점의 목록입니다. 리포트를 만드는 동안 폴더가 바뀌면(빌드가 아직 실행 중 등) 그 상태가 그대로 비교됩니다.
- 텍스트 파일의 줄 단위 차이는 보여 주지 않습니다. 같은 폴더에서 빌드했다면 전의 내용은 이미 없으므로, 내용을 비교하려면 빌드 전에 필요한 파일만 따로 복사해 둡니다.

## 테스트

```powershell
.\test.cmd
```

임시 폴더에 리포트 CSV를 직접 만들어 확인합니다: 생성·삭제·크기가 다른 갱신·크기가 같고 해시가 다른 갱신·변경 없음·`rewritten`·`UNKNOWN`, 해시로 복사본 찾기(이름이 같은 것 먼저, 빈 파일 제외), extension과 `area`, 폴더 생성·삭제, `basis`(`sha256` / `size-time` / `size`, 한쪽만 해시, 예전 형식, `hashed` 키가 없는 summary), 제외 폴더가 다른 리포트와 `--exclude-dir`, 전과 후의 순서, `SCOPE`, `HYBRIS_ROOT`로 이름 읽기(`SCOPE`와 함께), `files.csv` 경로 입력, 쉼표·따옴표가 있는 경로, `\`와 `/`, summary 없는 리포트, 잘못된 행과 같은 경로, 불완전한 리포트와 `errors.csv`, 인자 오류.

## 소스 구조

```text
src/execute/
└── Execute.java                   실행 클래스: EDIT HERE 설정, 인자 처리, 콘솔 요약
src/com/tools/filelistdiff/
├── ReportSnapshot.java            리포트 폴더 찾기, files.csv·dirs.csv·summary.csv·errors.csv 읽기, 경로 정규화, 범위·제외
├── Compatibility.java             비교 전 확인, 경고, basis 결정
├── FileListDiffAnalyzer.java      판정, rewritten, 복사본 찾기, extension 찾기
├── ReportWriter.java              결과 CSV 출력
└── Csv.java                       CSV 읽기·쓰기
test/com/tools/filelistdiff/
└── FileListDiffAnalyzerTest.java  JUnit 없이 실행하는 테스트
```
