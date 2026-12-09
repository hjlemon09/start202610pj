# file-list-analyzer

지정한 **루트 폴더 아래의 모든 파일**(하위 폴더 포함)을 찾아 경로, 크기, 확장자 등을 CSV로 출력하는 범용 도구입니다. SAP Commerce와 관계없이 어떤 폴더에도 쓸 수 있습니다.

- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.
- 파일 내용은 읽지 않습니다. 파일 시스템의 속성(크기, 수정 시각)만 읽습니다.
- 폴더를 가리키는 심볼릭 링크·정션은 따라가지 않습니다(같은 파일을 두 번 세거나 순환하지 않도록).

## 실행

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다. 이클립스에서는 이 폴더를 프로젝트로 가져와(`.project`, `.classpath` 포함) `execute.Execute`를 Java Application으로 실행하면 됩니다. JRE System Library는 JavaSE-21이어야 합니다.

```java
static final String ROOT_DIR = "";                    // 루트 폴더. 비어 있으면 실행하지 않음(종료 코드 2)
static final String[] EXCLUDED_DIRS = {};             // 예: ".git", "node_modules". 이 이름의 폴더(대소문자 무시) 아래는 건너뜀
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
| `--out <폴더>` | 생략하면 `reports` |

메모리 등 JVM 옵션은 `FILE_LIST_ANALYZER_OPTS`로 넘깁니다. 예: `$env:FILE_LIST_ANALYZER_OPTS='-Xmx2g'`
파일 100,000개마다 진행 상황을 출력합니다.

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상 |
| `1` | 읽지 못한 파일·폴더가 있음(권한 등. `errors.csv` 참고. 나머지 결과는 출력됨), 또는 실행 오류 |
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

### 그 밖의 파일

| 파일 | 내용 |
|---|---|
| `extensions.csv` | 확장자별 `file_count`, `total_size`. 파일 수가 많은 순 |
| `errors.csv` | 읽지 못한 경로와 오류 |
| `summary.csv` | 루트, 제외 폴더와 건너뛴 폴더 수, 파일 수, 전체 크기, 확장자 수, 오류 수, `complete` |

## 테스트

```powershell
.\test.cmd
```

확장자 추출, 하위 폴더 탐색, 제외 폴더(대소문자 무시), 정렬, 크기·확장자 집계, CSV 형식, 루트 폴더 미지정/없음을 확인합니다.

## 소스 구조

```text
src/execute/Execute.java                      실행 클래스: EDIT HERE 설정, 인자 처리, 콘솔 요약
src/com/tools/filelist/FileListAnalyzer.java  폴더 탐색, 확장자 집계, CSV 출력
src/com/tools/filelist/Csv.java               CSV 쓰기
test/com/tools/filelist/FileListAnalyzerTest.java  JUnit 없이 실행하는 테스트
```
