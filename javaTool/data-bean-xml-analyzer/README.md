# data-bean-xml-analyzer

extension-resource-analyzer의 결과(`resource-files.csv`)를 바탕으로, extension 안의 **`*-beans.xml`(SAP Commerce의 데이터 빈 정의)을 읽어 `<bean>`, `<enum>` 정의를 모두 일람**으로 만듭니다.

```text
extension-analyzer ──▶ extension-resource-analyzer ──(resource-files.csv)──▶ data-bean-xml-analyzer
```

- SAP Commerce는 빌드 때 `*-beans.xml`의 정의마다 Java 클래스(DTO, 이벤트, enum)를 생성합니다. 생성된 `.java`는 extension 폴더가 아니라 platform 쪽 생성 폴더에 생기므로, extension의 파일 목록이나 `.java` 분석만으로는 이 클래스들을 알 수 없습니다.
- 같은 클래스를 여러 extension의 `*-beans.xml`에서 정의할 수 있고, 빌드는 그 정의를 합칩니다(속성 추가). 결과의 `other_extensions`, `data-bean-classes.csv`로 어느 extension들이 같은 클래스를 정의하는지 알 수 있습니다.
- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.
- 파일 목록은 `resource-files.csv`에서 가져오고, 각 파일은 그 행의 `file_path`에서 읽습니다. 소스 폴더를 따로 훑지 않습니다.

## 판단 방식

### 대상 파일

`resource-files.csv`에서 파일 이름이 `beans.xml`로 끝나는 행(대소문자 무시)을 읽습니다. 그중 **루트가 네임스페이스 없는 `<beans>`이고 DOCTYPE이 없는 파일**을 데이터 빈 정의 파일(`DATA_BEAN_XML`)로 봅니다.

| `status` | 뜻 |
|---|---|
| `DATA_BEAN_XML` | 데이터 빈 정의 파일(beans.xsd). 정의를 읽음 |
| `NOT_DATA_BEAN_XML` | 이름은 `beans.xml`로 끝나지만 데이터 빈 정의가 아님. Spring 네임스페이스가 있는 Spring 설정, DOCTYPE(Spring DTD)이 있는 예전 형식 Spring 설정, 루트가 `<beans>`가 아닌 파일. 이유는 `message`에 적음 |
| `PARSE_ERROR` | XML 문법 오류. 오류 전까지 읽은 정의는 출력함 |
| `NOT_FOUND`, `READ_ERROR` | 파일을 읽지 못함 |

- 외부 DTD와 외부 엔티티는 읽지 않습니다(네트워크 접속 없음).
- XML 선언의 인코딩(예: `ISO-8859-1`)을 따릅니다.

### 정의

루트 바로 아래의 요소를 읽습니다.

| `kind` | 요소 |
|---|---|
| `bean` | `<bean class="...">` |
| `event` | `<bean class="..." type="event">` |
| `enum` | `<enum class="...">` |

- `members`: `bean`/`event`는 `<property name="...">`의 이름, `enum`은 `<value>`의 값입니다.
- `class`는 쓰인 그대로이고(`com.x.Page<T>`처럼 타입 파라미터가 붙을 수 있음), `raw_class`는 타입 파라미터를 뺀 이름입니다.
- 주석 안의 정의는 읽지 않습니다.

## 실행

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다. 이클립스에서는 이 폴더를 프로젝트로 가져와(`.project`, `.classpath` 포함) `execute.Execute`를 Java Application으로 실행하면 됩니다. JRE System Library는 JavaSE-21이어야 합니다.

```java
static final String[] TARGET_EXTENSIONS = {          // 분석대상 extension 이름. 비워 두면 resource-files.csv의 extension 전체
        "mmmcore", "mmmfacades",
};
static final String RESOURCE_REPORT = "../extension-resource-analyzer/reports"; // resource-files.csv, 결과 폴더, 또는 reports 폴더
static final String[] EXCLUDED_DIRS = {};            // 예: "testsrc". 이 이름의 폴더 아래 파일은 제외
static final String OUT_DIR = "reports";
```

- `RESOURCE_REPORT`에 reports 폴더를 주면 그 안의 `yyyyMMdd_HHmmss_…` 결과 폴더 중 가장 최신 것을 씁니다.
- 지정한 extension이 `resource-files.csv`에 없으면 `NOT_IN_REPORT`로 표시하고 종료 코드 1을 돌려줍니다.
- `resource-files.csv`의 `file_path`는 extension-resource-analyzer를 실행한 PC의 절대 경로입니다. **같은 PC에서 실행**해야 파일을 읽을 수 있습니다.

```powershell
.\run.cmd
```

### 2. 명령행 인자로 실행

인자를 하나라도 주면 `EDIT HERE` 설정은 **모두 무시**됩니다.

```powershell
.\run.cmd --exclude-dir testsrc mmmcore mmmfacades
```

| 인자 | 설명 |
|---|---|
| `--resource-report <csv\|폴더>` | 생략하면 `../extension-resource-analyzer/reports` |
| `--exclude-dir <이름>` | 여러 번 줄 수 있음 |
| `--out <폴더>` | 생략하면 `reports` |
| `extension-name ...` | 분석대상 extension. 생략하면 resource-files.csv의 extension 전체 |

메모리 등 JVM 옵션은 `DATA_BEAN_XML_ANALYZER_OPTS`로 넘깁니다.

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상 |
| `1` | 지정한 extension이 resource-files.csv에 없음(`NOT_IN_REPORT`), 읽지 못했거나 문법 오류인 파일이 있음, 원본 리포트가 `scan_complete=false`, 또는 실행 오류 |
| `2` | 인자 오류 |

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더에 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

### `data-beans.csv` (정의 일람)

정의 하나당 한 행(extension, 파일, 파일 안의 순서).

| 열 | 내용 |
|---|---|
| `extension`, `extension_relative_dir`, `relative_path`, `file_path`, `generated_source` | 파일(resource-files.csv의 값 그대로) |
| `line` | 정의 시작 태그의 줄 번호 |
| `kind` | `bean`, `event`, `enum` |
| `class`, `raw_class`, `simple_name` | 쓰인 클래스, 타입 파라미터를 뺀 클래스, 단순 이름 |
| `extends`, `template`, `abstract`, `deprecated` | 같은 이름의 속성 값(없으면 빈 값) |
| `member_count`, `members` | 속성 이름 또는 enum 값(`;` 구분) |
| `other_extensions` | 같은 클래스를 정의한 다른 extension(`;` 구분). 값이 있으면 정의가 합쳐짐 |
| `description` | `<description>` 텍스트(공백은 하나로 줄임, 최대 200자) |

### `data-bean-classes.csv` (클래스별)

클래스(`raw_class`) 하나당 한 행. 정의한 extension 수가 많은 순, 같으면 이름순. 열은 `raw_class`, `simple_name`, `kinds`, `definition_count`, `extension_count`, `extensions`, `extends`, `member_count`(합친 속성 수), `examples`(`extension:relative_path:줄`, 최대 3개)입니다.

### `bean-xml-files.csv`

대상 파일 하나당 한 행. `status`(위 「대상 파일」), 종류별 정의 수(`bean_count`, `event_count`, `enum_count`), `message`.

### `targets.csv`, `summary.csv`

| 파일 | 내용 |
|---|---|
| `targets.csv` | extension마다 `status`(`FOUND`, `NO_BEANS_XML`, `NOT_IN_REPORT`), resource-files.csv 행 수, `beans.xml`로 끝나는 파일 수, 제외 폴더로 뺀 수, 데이터 빈 정의 파일 수, 읽지 못한 파일 수, 종류별 정의 수 |
| `summary.csv` | 사용한 resource-files.csv, 원본의 `scan_complete`, 대상 방식, 파일 상태별 수, 종류별 정의 수, 클래스 수, 여러 extension에서 정의된 클래스 수, `complete`, 경고 |

## 한계

- 파일 이름이 `beans.xml`로 끝나지 않는 데이터 빈 정의 파일은 보지 않습니다(SAP의 이름 규칙은 `<extension>-beans.xml`).
- jar 안의 `*-beans.xml`과 resource-files.csv에 없는 파일은 보지 않습니다.
- 정의를 합친 최종 결과(실제로 생성되는 클래스의 모든 속성)는 만들지 않습니다. `data-bean-classes.csv`의 `member_count`는 조사 범위 안의 정의를 합친 수입니다.

## 테스트

```powershell
.\test.cmd
```

임시 폴더에 가짜 `*-beans.xml`과 가짜 extension-resource-analyzer 결과를 만들어 확인합니다: bean, event, enum, 타입 파라미터가 붙은 클래스, 속성 값, description, ISO-8859-1 파일, 주석 안의 정의 무시, Spring 네임스페이스·DTD 파일 구분(DTD를 읽지 않음), 문법 오류, 없는 파일, 제외 폴더, 여러 extension의 정의 합치기, 대상 상태, 최신 결과 폴더 선택, `scan_complete=false`, CSV 형식.

## 소스 구조

```text
src/execute/
└── Execute.java                  실행 클래스: EDIT HERE 설정, 인자 처리, 콘솔 요약
src/com/sapcommerce/databean/
├── DataBeanXmlAnalyzer.java      리포트 찾기, 대상 파일 고르기, 결과 정리
├── DataBeanXmlParser.java        *-beans.xml 1개 읽기(SAX, 외부 DTD·엔티티 차단)
├── ReportWriter.java             결과 CSV 출력
└── Csv.java                      CSV 읽기(행 단위 스트리밍)/쓰기
test/com/sapcommerce/databean/
└── DataBeanXmlAnalyzerTest.java  JUnit 없이 실행하는 테스트
```
