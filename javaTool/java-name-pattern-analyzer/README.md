# java-name-pattern-analyzer

extension-resource-analyzer의 결과(`resource-files.csv`)를 바탕으로, 지정한 extension 안에 있는 **`.java` 파일 이름을 카멜케이스 단어로 나누고, 끝 단어부터 같은 것끼리 재귀적으로 그룹화**해서 CSV로 출력합니다.

```text
extension-analyzer ──▶ extension-resource-analyzer ──(resource-files.csv)──▶ java-name-pattern-analyzer
```

- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.
- 소스 폴더는 읽지 않습니다. 파일 목록은 `resource-files.csv`에서만 가져옵니다.

## 그룹화 방식

1. `file_extension`이 `java`인 행의 파일 이름에서 `.java`를 뺀 이름(클래스 이름)을 카멜케이스 단어로 나눕니다.
   `DefaultProductFacade` → `Default` `Product` `Facade`
2. **레벨 1**: 마지막 단어가 같은 파일끼리 그룹(`Facade`).
3. **레벨 2**: 그 안에서 마지막 두 단어가 같은 파일끼리 소그룹(`ProductFacade`).
4. **레벨 3**: 그 안에서 마지막 세 단어가 같은 파일끼리 소그룹(`DefaultProductFacade`). 단어가 남아 있는 한 같은 방식으로 계속 내려갑니다.

```text
Facade                      (6)   레벨 1
    ProductFacade           (3)   레벨 2
        DefaultProductFacade(2)   레벨 3
    CartFacade              (2)   레벨 2
Service                     (2)
    ProductService          (2)
```

- 파일 수가 `MIN_GROUP_SIZE`(기본 2) 미만인 그룹은 출력하지 않습니다. 그 아래 소그룹도 파일 수가 더 적으므로 같이 빠집니다. `1`로 하면 파일 1개뿐인 접미사까지 모두 출력합니다.
- 같은 이름의 클래스가 여러 extension(또는 여러 패키지)에 있으면 파일마다 셉니다(`file_count`). 서로 다른 이름 수는 `class_name_count`입니다.
- 형제 그룹은 파일 수가 많은 순, 같으면 접미사 이름순입니다. `group_id`는 이 순서로 매긴 계층 번호(`1`, `1.1`, `1.1.1` …)입니다.

### 카멜케이스 분리 규칙

| 규칙 | 예 |
|---|---|
| 소문자나 숫자 뒤의 대문자에서 새 단어 | `DefaultProductFacade` → `Default` `Product` `Facade` |
| 대문자가 이어지면 한 단어(약어). 그 뒤에 소문자가 오면 마지막 대문자부터 다음 단어 | `HTTPRequestHandler` → `HTTP` `Request` `Handler`, `IOUtils` → `IO` `Utils`, `MyDAO` → `My` `DAO` |
| 숫자는 앞 단어에 붙음 | `Base64Encoder` → `Base64` `Encoder`, `MD5Hash` → `MD5` `Hash` |
| 영문자·숫자 이외(`_`, `-`, `$`)는 구분자로 쓰고 버림 | `package-info` → `package` `info`, `My_Constants` → `My` `Constants` |

- 단어는 대소문자를 그대로 비교합니다(`DAO`와 `Dao`는 다른 단어).
- 약어 뒤에 복수형 `s`가 붙은 이름(`URLs`)은 `UR` `Ls`로 나뉩니다.

## 실행

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다. 이클립스에서는 이 폴더를 프로젝트로 가져와(`.project`, `.classpath` 포함) `execute.Execute`를 Java Application으로 실행하면 됩니다. JRE System Library는 JavaSE-21이어야 합니다.

```java
static final String[] TARGET_EXTENSIONS = {          // 분석대상 extension 이름. 비워 두면 resource-files.csv의 extension 전체
        "mmmcore", "mmmfacades",
};
static final String RESOURCE_REPORT = "../extension-resource-analyzer/reports"; // resource-files.csv, 결과 폴더, 또는 reports 폴더
static final int MIN_GROUP_SIZE = 2;                 // 파일이 이 수 이상인 그룹만 출력. 1이면 전부
static final String[] EXCLUDED_DIRS = {};            // 예: "gensrc", "testsrc". 이 이름의 폴더 아래 .java는 제외
static final String OUT_DIR = "reports";
```

- `RESOURCE_REPORT`에 reports 폴더를 주면 그 안의 `yyyyMMdd_HHmmss_…` 결과 폴더 중 가장 최신 것을 씁니다.
- extension-resource-analyzer를 `TARGET_EXTENSIONS` 일부만 대상으로 돌렸다면, 여기서 지정한 extension이 그 결과에 들어 있어야 합니다. 없으면 `NOT_IN_REPORT`로 표시하고 종료 코드 1을 돌려줍니다.
- SAP Commerce의 `gensrc`(자동 생성 모델 클래스)나 `testsrc`(테스트)를 빼고 보고 싶으면 `EXCLUDED_DIRS`에 넣습니다.

```powershell
.\run.cmd
```

### 2. 명령행 인자로 실행

인자를 하나라도 주면 `EDIT HERE` 설정은 **모두 무시**됩니다.

```powershell
.\run.cmd --exclude-dir gensrc mmmcore mmmfacades
```

| 인자 | 설명 |
|---|---|
| `--resource-report <csv\|폴더>` | 생략하면 `../extension-resource-analyzer/reports` |
| `--min-group-size <n>` | 생략하면 `2` |
| `--exclude-dir <이름>` | 여러 번 줄 수 있음 |
| `--out <폴더>` | 생략하면 `reports` |
| `extension-name ...` | 분석대상 extension. 생략하면 resource-files.csv의 extension 전체 |

메모리 등 JVM 옵션은 `JAVA_NAME_PATTERN_ANALYZER_OPTS`로 넘깁니다. 예: `$env:JAVA_NAME_PATTERN_ANALYZER_OPTS='-Xmx2g'`

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상 |
| `1` | 지정한 extension이 resource-files.csv에 없음(`NOT_IN_REPORT`), 원본 리포트가 `scan_complete=false`, 또는 실행 오류 |
| `2` | 설정/인자 오류(예: `MIN_GROUP_SIZE`가 0 이하) |

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더에 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

### `name-groups.csv` (본 결과)

그룹 하나당 한 행. 트리 순서(부모 다음에 자식)로 나옵니다.

| 열 | 내용 |
|---|---|
| `group_id`, `parent_group_id` | 계층 번호(`1.1.1`)와 부모 그룹 번호(레벨 1은 빈 값) |
| `level` | 접미사 단어 수 |
| `tree` | 레벨만큼 들여쓴 접미사(엑셀에서 트리처럼 보기용) |
| `suffix`, `suffix_words` | 접미사(`ProductFacade`)와 단어를 공백으로 나눈 것(`Product Facade`) |
| `added_word` | 이 레벨에서 앞에 붙은 단어(`Product`) |
| `file_count` | 이름이 이 접미사로 끝나는 `.java` 파일 수 |
| `class_name_count` | 그중 서로 다른 클래스 이름 수 |
| `exact_name_count` | 이름 전체가 이 접미사와 같은 파일 수(`ProductFacade.java` 자체) |
| `subgroup_count` | 출력된 소그룹 수 |
| `extension_count`, `extensions` | 파일이 속한 extension 수와 목록(`;` 구분) |
| `examples` | 클래스 이름 예(이름순 최대 5개, `;` 구분) |

### `extension-groups.csv`

**extension별로** 그룹마다 몇 개가 있고 어떤 파일인지 보는 표입니다. **파일 경로 하나당 한 행**(extension × 그룹 × 파일)입니다. 한 파일은 자기가 속한 그룹(레벨 1, 2, 3 …)마다 한 번씩 나옵니다. 그 extension의 파일이 하나라도 들어 있는 그룹만 나옵니다.

순서는 extension(대상 순서: 지정 순서, 전체일 때는 resource-files.csv에 나온 순서) → 그룹(`name-groups.csv`와 같은 트리 순서) → 파일(`relative_path` 순)입니다. 그룹 자체는 전체 기준(`MIN_GROUP_SIZE` 이상)으로 정한 것이라, 한 extension에서는 1개뿐인 그룹도 나옵니다. 개수 열은 그룹 단위 값이라 같은 그룹의 행에는 같은 값이 반복됩니다.

| 열 | 내용 |
|---|---|
| `extension`, `extension_relative_dir` | extension 이름과 폴더 |
| `group_id`, `parent_group_id`, `level`, `tree`, `suffix` | `name-groups.csv`와 같은 그룹 |
| `file_count` | 이 extension에서 그룹에 속한 `.java` 파일 수 |
| `class_name_count` | 그중 서로 다른 클래스 이름 수 |
| `group_file_count` | 그룹 전체(모든 대상 extension)의 파일 수 |
| `extension_share_percent` | `file_count` / `group_file_count` × 100 (소수 첫째 자리) |
| `class_name` | 이 행의 파일의 클래스 이름 |
| `relative_path` | 이 행의 파일의 extension 폴더 기준 경로 |
| `file_path` | 이 행의 파일의 절대 경로(resource-files.csv 값 그대로) |

엑셀에서 `extension`과 `group_id`(또는 `suffix`) 열로 필터하면 그 extension의 그룹에 속한 파일 목록을 볼 수 있습니다. 그룹마다 한 번씩만 보려면 `level`로 한 레벨만 거르거나, 그룹 단위 요약은 `name-groups.csv`를 씁니다.

### `java-files.csv`

대상 `.java` 파일 하나당 한 행(extension, 경로 순).

| 열 | 내용 |
|---|---|
| `extension`, `extension_relative_dir`, `relative_path`, `file_path` | resource-files.csv의 값 그대로 |
| `class_name`, `words`, `word_count` | 클래스 이름, 카멜케이스 단어(공백 구분), 단어 수 |
| `deepest_group_id`, `deepest_group_suffix`, `deepest_group_level`, `deepest_group_file_count` | 이 파일이 속한, 출력된 그룹 중 가장 깊은 것. 마지막 단어부터 혼자라 그룹이 없으면 빈 값 |
| `suffix_level_1`, `suffix_level_2`, … | 마지막 1단어, 2단어 … 접미사. 엑셀 필터로 그룹 구성원을 볼 때 씀. 단어 수보다 큰 레벨은 빈 값. 열 개수는 가장 긴 이름의 단어 수 |

### `targets.csv`, `summary.csv`

| 파일 | 내용 |
|---|---|
| `targets.csv` | extension마다 `status`(`FOUND`, `NO_JAVA_FILES`, `NOT_IN_REPORT`), resource-files.csv 행 수, `.java` 수, 제외 폴더로 뺀 `.java` 수 |
| `summary.csv` | 사용한 resource-files.csv, 원본의 `scan_complete`, 대상 방식(`SPECIFIED`/`ALL_IN_REPORT`), `.java` 수, 서로 다른 클래스 이름 수, 그룹 수, 레벨 1 그룹 수, 최대 레벨, 최대 단어 수, `complete`, 경고 |

## 테스트

```powershell
.\test.cmd
```

임시 폴더에 가짜 extension-resource-analyzer 결과를 만들어 확인합니다.
- 카멜케이스 분리(약어, 숫자, 구분자)
- 최신 결과 폴더 선택, 대상 상태(`FOUND`/`NO_JAVA_FILES`/`NOT_IN_REPORT`)
- 제외 폴더(대소문자 무시)
- 재귀 그룹과 `group_id`, 정렬, `MIN_GROUP_SIZE` 1/2
- `extension-groups.csv`의 1파일 1행(extension·그룹·파일 순서), 개수, 비율, 파일 경로
- `java-files.csv`의 가장 깊은 그룹과 레벨별 접미사, CSV 형식
- 원본 `scan_complete=false`, 리포트 없음, 잘못된 설정

## 소스 구조

```text
src/execute/
└── Execute.java                  실행 클래스: EDIT HERE 설정, 인자 처리, 콘솔 요약
src/com/sapcommerce/javaname/
├── NamePatternAnalyzer.java      리포트 찾기, .java 추출, 접미사 트리(그룹) 작성
├── CamelCase.java                카멜케이스 분리
├── ReportWriter.java             결과 CSV 출력
└── Csv.java                      CSV 읽기(행 단위 스트리밍)/쓰기
test/com/sapcommerce/javaname/
└── NamePatternAnalyzerTest.java  JUnit 없이 실행하는 테스트
```
