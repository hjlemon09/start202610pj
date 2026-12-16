# file-list-analyzer

지정한 **루트 폴더 아래의 모든 파일**(하위 폴더 포함)을 찾아 경로, 크기, 확장자 등을 CSV로 출력하는 범용 도구입니다. SAP Commerce와 관계없이 어떤 폴더에도 쓸 수 있습니다.

- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.
- 기본으로 파일 내용은 읽지 않습니다. 파일 시스템의 속성(크기, 수정 시각)만 읽습니다. `--hash`를 주면 파일마다 SHA-256을 계산합니다.
- 심볼릭 링크·정션은 따라가지 않습니다(같은 파일을 두 번 세거나 순환하지 않도록). `errors.csv`에 `LINK`로 남지만 오류로 세지 않습니다.

## 빌드 전후 비교에 쓸 때

빌드 전과 후에 같은 폴더의 리포트를 하나씩 만들고, 두 리포트를 [file-list-diff-analyzer](../file-list-diff-analyzer/README.md)로 비교합니다. 이때는 `--hash --dirs`를 켭니다. 해시가 없으면 크기가 같고 내용만 바뀐 파일을 구분할 수 없고, 폴더 목록이 없으면 빈 폴더의 생성·삭제를 알 수 없습니다.

```powershell
.\run.cmd --root C:\hybris\hybris --hash --dirs --exclude-dir log --exclude-dir temp
```

두 리포트를 만들 때 제외 폴더(`--exclude-dir`)를 같게 합니다.

## 실행

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다. 이클립스에서는 이 폴더를 프로젝트로 가져와(`.project`, `.classpath` 포함) `execute.Execute`를 Java Application으로 실행하면 됩니다. JRE System Library는 JavaSE-21이어야 합니다.

```java
static final String ROOT_DIR = "";                    // 루트 폴더. 비어 있으면 실행하지 않음(종료 코드 2)
static final String[] EXCLUDED_DIRS = {};             // 예: ".git", "node_modules". 이 이름의 폴더(대소문자 무시) 아래는 건너뜀
static final boolean HASH = false;                    // true: 파일마다 SHA-256을 files.csv의 sha256 열에 기록
static final boolean INCLUDE_DIRS = false;            // true: 폴더 목록을 dirs.csv로 출력
static final int THREADS = 0;                         // 해시 계산 스레드 수. 0이면 CPU 수
static final String OUT_DIR = "reports";
```

```powershell
.\run.cmd
```

### 2. 명령행 인자로 실행

인자를 하나라도 주면 `EDIT HERE` 설정은 **모두 무시**됩니다.

```powershell
.\run.cmd C:\work\project --exclude-dir .git --exclude-dir node_modules
```

| 인자 | 설명 |
|---|---|
| `--root <폴더>` (또는 폴더만) | 루트 폴더. 필수 |
| `--exclude-dir <이름>` | 건너뛸 폴더 이름. 여러 번 줄 수 있음 |
| `--hash` | 파일마다 SHA-256을 계산 |
| `--dirs` | 폴더 목록을 `dirs.csv`로 출력 |
| `--threads <n>` | 해시 계산 스레드 수. 생략하면 CPU 수 |
| `--out <폴더>` | 생략하면 `reports` |

메모리 등 JVM 옵션은 `FILE_LIST_ANALYZER_OPTS`로 넘깁니다. 예: `$env:FILE_LIST_ANALYZER_OPTS='-Xmx2g'`
파일 100,000개마다, 해시는 10,000개마다 진행 상황을 출력합니다. 해시는 모든 파일을 끝까지 읽으므로 SAP Commerce 전체는 몇 분 걸릴 수 있습니다.

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상 |
| `1` | 읽지 못한 파일·폴더가 있거나 해시를 계산하지 못한 파일이 있음(권한 등. `errors.csv` 참고. 나머지 결과는 출력됨), 또는 실행 오류 |
| `2` | 설정/인자 오류(루트 폴더 미지정, 폴더 없음 등) |

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더에 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

### `files.csv` (본 결과)

파일 하나당 한 행. `relative_path` 순(대소문자 무시)입니다.

| 열 | 내용 |
|---|---|
| `file_path` | 절대 경로 |
| `size` | 크기(바이트) |
| `extension` | 확장자. 마지막 `.` 뒤를 소문자로(`a.tar.GZ` → `gz`). `.`이 없거나 맨 앞(`.gitignore`)·맨 뒤에만 있으면 빈 값 |
| `file_name` | 파일 이름 |
| `relative_path` | 루트 폴더 기준 경로 |
| `last_modified` | 마지막 수정 시각(`yyyy-MM-dd HH:mm:ss`, 실행한 PC의 시간대) |
| `last_modified_ms` | 마지막 수정 시각(epoch 밀리초). 비교할 때 초 단위보다 정확하게 보기 위함 |
| `sha256` | SHA-256(소문자 16진수). `--hash`일 때만 값이 있음. 읽지 못한 파일은 비어 있고 `errors.csv`에 `HASH_ERROR` |

앞의 6열은 예전과 같고, 뒤의 2열이 추가되었습니다.

### 그 밖의 파일

| 파일 | 내용 |
|---|---|
| `extensions.csv` | 확장자별 `file_count`, `total_size`. 파일 수가 많은 순 |
| `dirs.csv` | (`--dirs`일 때) 폴더마다 `relative_path`, `last_modified`. 루트 자신과 제외 폴더는 나오지 않음 |
| `errors.csv` | `path`, `error`, `kind`(`READ_ERROR` / `HASH_ERROR` / `LINK`), `relative_path` |
| `summary.csv` | 루트, 제외 폴더와 건너뛴 폴더 수, 파일 수, 전체 크기, 확장자 수, 오류 수(`LINK` 제외), `complete`, `format_version`(`2`), `created_at`, `hashed`, `hashed_count`, `hash_error_count`, `include_dirs`, `dir_count`, `link_count` |

## 테스트

```powershell
.\test.cmd
```

확장자 추출, 하위 폴더 탐색, 제외 폴더(대소문자 무시), 정렬, 크기·확장자 집계, CSV 형식, 루트 폴더 미지정/없음, 옵션이 없을 때 해시와 `dirs.csv`가 없음, `--hash`의 SHA-256 값(빈 파일 포함), `--dirs`의 폴더 목록(빈 폴더 포함, 제외 폴더 빠짐), summary의 추가 키를 확인합니다.

## 소스 구조

```text
src/execute/Execute.java                      실행 클래스: EDIT HERE 설정, 인자 처리, 콘솔 요약
src/com/tools/filelist/FileListAnalyzer.java  폴더 탐색, 해시 계산, 확장자 집계, CSV 출력
src/com/tools/filelist/Csv.java               CSV 읽기·쓰기
test/com/tools/filelist/FileListAnalyzerTest.java  JUnit 없이 실행하는 테스트
```
