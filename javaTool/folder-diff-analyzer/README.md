# folder-diff-analyzer

**두 루트 폴더**(왼쪽 `LEFT_DIR`, 오른쪽 `RIGHT_DIR`) 아래의 **모든 파일과 폴더**(하위 폴더 포함)를 상대 경로로 맞춰 비교하고, 다른 것을 CSV 리포트로 출력하는 범용 도구입니다. SAP Commerce와 관계없이 어떤 폴더 두 개에도 쓸 수 있습니다(소스 트리 두 버전, 배포본과 백업, 압축을 푼 두 zip 등).

- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.
- 폴더를 가리키는 심볼릭 링크·정션은 따라가지 않습니다(`problems.csv`에 `LINK`).
- 빌드 단계 전·후 비교(extension, 복사본 찾기, 빌드 명령 실행)가 필요하면 [build-diff-analyzer](../build-diff-analyzer/README.md)를 씁니다.

## 판정

경로마다 하나의 `status`가 나옵니다.

| status | 뜻 |
|---|---|
| `SAME` | 양쪽에 같은 파일이 있음(폴더는 양쪽에 있음. 그 안의 내용은 경로별로 따로 비교) |
| `DIFFERENT` | 양쪽에 파일이 있고 `MODE`의 기준으로 다름 |
| `LEFT_ONLY` | 왼쪽에만 있음 |
| `RIGHT_ONLY` | 오른쪽에만 있음 |
| `TYPE_DIFFERENT` | 한쪽은 파일, 다른 쪽은 폴더 |
| `UNKNOWN` | 내용을 읽지 못해 판정하지 못함(`detail`에 이유) |

`MODE`(파일 비교 방법):

| MODE | 기준 |
|---|---|
| `content` (기본) | 크기가 다르면 `DIFFERENT`. 크기가 같으면 양쪽 SHA-256을 계산해 비교. 수정 시각은 기록만 함 |
| `size` | 크기만 비교(빠름. 크기가 같고 내용이 다른 파일은 `SAME`) |
| `size-time` | 크기와 수정 시각(밀리초)으로 비교(빠름. 내용은 읽지 않음) |

한쪽에만 있는 폴더는 그 폴더 한 행과, 그 안의 파일·폴더 각각의 행이 모두 나옵니다.

## 실행

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다. 이클립스에서는 이 폴더를 프로젝트로 가져와(`.project`, `.classpath` 포함) `execute.Execute`를 Java Application으로 실행하면 됩니다. JRE System Library는 JavaSE-21이어야 합니다.

| 설정 | 내용 |
|---|---|
| `LEFT_DIR`, `RIGHT_DIR` | 비교할 두 루트 폴더. 둘 중 하나라도 비어 있으면 실행하지 않음(종료 코드 2) |
| `MODE` | `content` / `size` / `size-time` |
| `EXCLUDED_DIRS` | 이 이름의 폴더(대소문자 무시)는 양쪽 모두 들어가지 않음. 예: `".git", "node_modules"` |
| `INCLUDE_SAME` | `true`이면 `SAME`인 파일·폴더도 `diff.csv`에 출력 |
| `IGNORE_CASE` | `true`이면 대소문자만 다른 경로(`Dir/A.txt`와 `dir/a.txt`)를 같은 경로로 맞춤. 이름의 대소문자가 다르면 `detail`에 적음 |
| `THREADS` | 내용 비교(해시) 스레드 수. `0`이면 CPU 수 |
| `OUT_DIR` | 결과 상위 폴더(기본 `reports`) |

```powershell
.\run.cmd
```

### 2. 명령행 인자로 실행

인자를 하나라도 주면 `EDIT HERE` 설정은 **모두 무시**됩니다. 폴더는 `--left`/`--right` 없이 순서대로 줘도 됩니다.

```powershell
.\run.cmd C:\work\old C:\work\new --exclude-dir .git --exclude-dir node_modules
```

```powershell
.\run.cmd --left C:\work\old --right C:\work\new --mode size-time --include-same --out C:\work\reports
```

| 인자 | 설명 |
|---|---|
| `--left <폴더>`, `--right <폴더>` (또는 폴더 두 개) | 비교할 두 루트 폴더. 필수 |
| `--mode content\|size\|size-time` | 생략하면 `content` |
| `--exclude-dir <이름>` | 들어가지 않을 폴더 이름. 여러 번 줄 수 있음 |
| `--include-same` | `SAME`도 `diff.csv`에 출력 |
| `--ignore-case` | 대소문자만 다른 경로를 같은 경로로 맞춤 |
| `--threads <n>` | 해시 스레드 수. 생략하면 CPU 수 |
| `--out <폴더>` | 생략하면 `reports` |

메모리 등 JVM 옵션은 `FOLDER_DIFF_ANALYZER_OPTS`로 넘깁니다. 예: `$env:FOLDER_DIFF_ANALYZER_OPTS='-Xmx4g'`

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상(두 폴더가 달라도 `0`. 같은지는 `summary.csv`의 `identical`과 콘솔의 `result:` 줄로 봅니다) |
| `1` | 읽지 못한 파일·폴더가 있음(`problems.csv`, `UNKNOWN`. 나머지 결과는 출력됨), 또는 실행 오류 |
| `2` | 설정/인자 오류(폴더 미지정, 폴더 없음, 두 폴더가 같거나 한쪽이 다른 쪽을 포함함, 잘못된 `MODE` 등) |

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더에 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

### `diff.csv` (본 결과)

다른 경로 하나당 한 행(`INCLUDE_SAME=true`이면 모든 경로). 폴더 단위로 정렬하므로(대소문자 무시) 폴더 행 바로 뒤에 그 안의 행이 옵니다.

| 열 | 내용 |
|---|---|
| `status` | 위의 판정 |
| `relative_path`, `parent_dir`, `name`, `file_extension` | 루트 기준 경로(`/` 구분), 그 폴더, 이름, 확장자(소문자, 파일만) |
| `left_type`, `right_type` | `FILE` / `DIR`. 없는 쪽은 비어 있음 |
| `left_size`, `right_size`, `size_diff` | 파일 크기(바이트)와 `right - left` |
| `left_modified`, `right_modified` | 수정 시각(`yyyy-MM-dd HH:mm:ss`, 실행한 PC의 시간대) |
| `left_sha256`, `right_sha256` | `content` 모드에서 크기가 같아 해시를 계산한 경우에만 |
| `left_path`, `right_path` | 실제 경로 |
| `detail` | `UNKNOWN`의 이유, 대소문자 차이(`IGNORE_CASE`) |

### 그 밖의 파일

| 파일 | 내용 |
|---|---|
| `directory-summary.csv` | 폴더마다(루트는 `.`) **그 아래 전체**(하위 폴더 포함)의 status별 파일 수, 다른 파일 수(`files_differing`), 한쪽에만 있는 폴더 수, 양쪽 파일 크기 합계. 그 폴더 자체의 `dir_status`와 깊이(`depth`). 다른 것이 있는 폴더만 나오므로, 위에서부터 따라 내려가며 어디가 다른지 찾을 수 있습니다 |
| `extension-summary.csv` | 확장자별 status별 파일 수와 크기 합계. 다른 파일이 많은 순 |
| `problems.csv` | 읽지 못한 파일·폴더(`READ_ERROR`), 따라가지 않은 링크(`LINK`), 일반 파일이 아닌 것(`OTHER`), `IGNORE_CASE`에서 한쪽 안에 대소문자만 다른 경로가 둘 있는 경우(`CASE_COLLISION`, 뒤의 것은 건너뜀) |
| `summary.csv` | 두 루트, 설정, 양쪽 파일·폴더 수, status별 파일·폴더 수, 내용은 같고 수정 시각만 다른 파일 수, 해시한 파일 수, 건너뛴 제외 폴더 수, 링크 수, 문제 수, 걸린 시간, `identical`(모두 같음), `complete`(모두 읽음) |

## 한계

- 파일 목록을 메모리에 모두 올립니다. 수십만 파일은 기본 메모리로 충분하지만, 부족하면 `FOLDER_DIFF_ANALYZER_OPTS=-Xmx4g`처럼 늘립니다.
- `content` 모드는 크기가 같은 파일을 양쪽 모두 끝까지 읽으므로 큰 폴더는 시간이 걸립니다. 빨리 훑어보려면 `size-time`을 씁니다(파일 시스템이 다르면, 예를 들어 FAT은 2초 단위라 시각이 조금씩 다를 수 있습니다).
- 이름이 바뀐(이동한) 파일은 `LEFT_ONLY`와 `RIGHT_ONLY` 두 행으로 나옵니다.
- 텍스트 파일의 줄 단위 차이는 보여 주지 않습니다. `DIFFERENT`인 파일은 `left_path`, `right_path`를 비교 도구(WinMerge, `git diff --no-index` 등)로 엽니다.
- 한쪽에서 읽지 못한 폴더 안의 내용은 다른 쪽에만 있는 것처럼 나옵니다. 이때는 `complete=false`, 종료 코드 `1`이므로 `problems.csv`를 먼저 봅니다.

## 테스트

```powershell
.\test.cmd
```

임시 폴더에 왼쪽·오른쪽 폴더를 만들어 확인합니다: 크기가 같고 내용이 다른 파일, 크기가 다른 파일, 같은 파일(수정 시각만 다름), 한쪽에만 있는 파일·폴더(빈 폴더 포함, 하위 폴더 포함), 파일과 폴더가 엇갈린 경로, 제외 폴더, 정렬 순서, `directory-summary.csv`·`extension-summary.csv`·`summary.csv`의 값, `size`·`size-time` 모드, `INCLUDE_SAME`, `IGNORE_CASE`, 인자 오류(같은 폴더, 포함 관계, 없는 폴더, 잘못된 모드).

## 소스 구조

```text
src/execute/
└── Execute.java                 실행 클래스: EDIT HERE 설정, 인자 처리, 콘솔 요약
src/com/tools/folderdiff/
├── FolderDiffAnalyzer.java      비교(크기, SHA-256, 수정 시각), 판정, 정렬
├── Snapshot.java                한 폴더의 파일·폴더 목록(링크는 따라가지 않음)
├── ReportWriter.java            결과 CSV 출력
└── Csv.java                     CSV 쓰기
test/com/tools/folderdiff/
└── FolderDiffAnalyzerTest.java  JUnit 없이 실행하는 테스트
```
