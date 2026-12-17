# java-file-detail-analyzer

extension-resource-analyzer의 결과(`resource-files.csv`)를 바탕으로, extension 안의 **`.java` 파일마다 선언된 타입이 클래스인지 인터페이스인지(enum, record, 어노테이션 포함)** 구분하고, **소스에 쓰인 어노테이션을 모두 찾아 일람**으로 만들고, **import 선언도 모두 출력**합니다.

```text
extension-analyzer ──▶ extension-resource-analyzer ──(resource-files.csv)──▶ java-file-detail-analyzer
```

- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.
- 파일 목록은 `resource-files.csv`에서 가져오고, 각 `.java` 파일의 소스는 그 행의 `file_path`에서 읽습니다. 소스 폴더를 따로 훑지 않습니다.
- 컴파일하지 않고 소스를 정적으로 읽습니다. 클래스 파일(`.class`), jar 안의 클래스는 보지 않습니다.

## 판단 방식

### 타입 종류(`type_kind`)

파일 안의 최상위 타입 선언 중 **파일 이름과 같은 이름의 타입**(없으면 첫 번째 최상위 타입)의 종류입니다.

| 값 | 선언 |
|---|---|
| `class` | `class` (abstract 여부는 `type_modifiers`에 나옴) |
| `interface` | `interface` |
| `enum` | `enum` |
| `record` | `record` |
| `annotation` | `@interface` (어노테이션 타입 선언) |
| `package-info` | `package-info.java` |
| `module-info` | `module-info.java` |
| `NONE` | 타입 선언이 없음 |

- 주석과 문자열, 텍스트 블록은 건너뛰므로 그 안의 `class` 등은 선언으로 보지 않습니다.
- 파일을 읽지 못했으면 빈 값입니다(`read_status` 참조).

### 어노테이션

`@이름` 또는 `@패키지.이름` 형태를 모두 찾습니다. Javadoc의 `@param`, `@author` 같은 주석 안의 `@`와 문자열 안의 `@`는 어노테이션으로 보지 않습니다. `@interface`(어노테이션 타입 선언)는 사용이 아니므로 세지 않습니다.

**이름 해결(`resolution`)**: 쓰인 이름을 Java의 규칙 순서대로 패키지가 붙은 이름(`annotation` 열)으로 바꿉니다.

| 값 | 방법 |
|---|---|
| `SAME_FILE` | 같은 파일에 선언된 타입(중첩 어노테이션 타입 등) |
| `IMPORT` | `import a.b.Name;` |
| `QUALIFIED` | 소스에 패키지가 붙은 이름으로 씀(`@org.foo.Name`) |
| `SAME_PACKAGE` | 같은 패키지의 타입. 조사한 파일에 선언이 있거나, 와일드카드 import가 없어서 같은 패키지일 수밖에 없는 경우 |
| `WILDCARD_IMPORT` | `import a.b.*;`. 조사한 파일 중에 `a.b.Name`이 선언돼 있거나 다른 파일이 `import a.b.Name;`으로 쓰고 있고, 후보가 하나뿐인 경우 |
| `JAVA_LANG` | `Override`, `Deprecated`, `SuppressWarnings`, `SafeVarargs`, `FunctionalInterface` |
| `UNRESOLVED` | 와일드카드 import 때문에 어느 패키지인지 정할 수 없음. `annotation`은 쓰인 이름 그대로이고, 가능한 후보를 `candidates`에 적음 |

**붙은 곳(`target`)**

| 값 | 위치 |
|---|---|
| `TYPE` | 클래스, 인터페이스, enum, record, 어노테이션 타입 선언 |
| `FIELD` | 필드(인터페이스 상수 포함) |
| `METHOD` | 메서드(어노테이션 타입의 요소 포함) |
| `CONSTRUCTOR` | 생성자 |
| `PARAMETER` | 메서드, 생성자의 파라미터 |
| `RECORD_COMPONENT` | record 헤더의 컴포넌트 |
| `ENUM_CONSTANT` | enum 상수 |
| `PACKAGE` | `package-info.java`의 package 선언 |
| `MODULE` | `module-info.java`의 module 선언 |
| `LOCAL` | 메서드 본문, 초기화 블록 안. 지역 변수와 **익명 클래스, 지역 클래스 안의 어노테이션**(예: 익명 클래스 메서드의 `@Override`)도 여기에 들어감 |
| `TYPE_USE` | 타입을 쓰는 자리(`List<@Valid Entry>`, `extends`/`implements` 뒤 등) |
| `ANNOTATION_ARGUMENT` | 다른 어노테이션의 인자 안에 쓴 어노테이션 |
| `OTHER` | 위 어느 것으로도 정하지 못함(필드 초기값의 괄호 안 등) |

`member`는 붙은 대상의 이름(타입 이름, 메서드 이름, 필드 이름, 파라미터 이름, enum 상수 이름, 패키지 이름)이고, `enclosing_type`은 `TYPE`이면 붙은 타입 자신, 그 밖에는 어노테이션이 쓰인 타입의 이름(패키지 포함, 중첩 타입은 `Outer.Inner`)입니다.

### import

파일의 `import` 선언을 소스에 쓰인 그대로(공백과 주석은 뺌) 모두 출력합니다. 종류(`kind`)는 다음과 같습니다.

| 값 | 선언 | `imported_type` |
|---|---|---|
| `SINGLE_TYPE` | `import a.b.Name;` | `a.b.Name` |
| `TYPE_ON_DEMAND` | `import a.b.*;` | 빈 값. `on_demand_of`에 `a.b` |
| `SINGLE_STATIC` | `import static a.b.Name.member;` | `a.b.Name`(멤버를 가진 타입) |
| `STATIC_ON_DEMAND` | `import static a.b.Name.*;` | `a.b.Name` |

`declared_in`은 import한 타입(`TYPE_ON_DEMAND`이면 `on_demand_of`)이 조사한 파일 안에 선언되어 있을 때 그 위치(`extension:relative_path`)입니다. 빈 값이면 SAP 표준, 라이브러리, JDK 쪽 타입이거나 패키지입니다.

- 실제로 그 타입을 소스에서 쓰는지는 보지 않습니다(쓰지 않는 import도 그대로 나옴).
- import 없이 패키지가 붙은 이름으로 쓰거나 같은 패키지라서 import가 없는 타입은 나오지 않습니다.

## 실행

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다. 이클립스에서는 이 폴더를 프로젝트로 가져와(`.project`, `.classpath` 포함) `execute.Execute`를 Java Application으로 실행하면 됩니다. JRE System Library는 JavaSE-21이어야 합니다.

```java
static final String[] TARGET_EXTENSIONS = {          // 분석대상 extension 이름. 비워 두면 resource-files.csv의 extension 전체
        "mmmcore", "mmmfacades",
};
static final String RESOURCE_REPORT = "../extension-resource-analyzer/reports"; // resource-files.csv, 결과 폴더, 또는 reports 폴더
static final String[] EXCLUDED_DIRS = {};            // 예: "gensrc", "testsrc", "addonsrc". 이 이름의 폴더 아래 .java는 제외
static final String OUT_DIR = "reports";
```

- `RESOURCE_REPORT`에 reports 폴더를 주면 그 안의 `yyyyMMdd_HHmmss_…` 결과 폴더 중 가장 최신 것을 씁니다.
- extension-resource-analyzer를 `TARGET_EXTENSIONS` 일부만 대상으로 돌렸다면, 여기서 지정한 extension이 그 결과에 들어 있어야 합니다. 없으면 `NOT_IN_REPORT`로 표시하고 종료 코드 1을 돌려줍니다.
- `resource-files.csv`의 `file_path`는 extension-resource-analyzer를 실행한 PC의 절대 경로입니다. **같은 PC에서 실행**해야 소스를 읽을 수 있습니다.
- SAP Commerce의 `gensrc`(자동 생성 모델 클래스), `testsrc`(테스트), `web/addonsrc`(빌드 때 AddOn에서 복사된 파일)를 빼고 보고 싶으면 `EXCLUDED_DIRS`에 넣습니다. 빼지 않으면 복사본의 어노테이션도 한 번 더 셉니다. 복사본인지는 결과의 `generated_source` 열로도 거를 수 있습니다.

```powershell
.\run.cmd
```

### 2. 명령행 인자로 실행

인자를 하나라도 주면 `EDIT HERE` 설정은 **모두 무시**됩니다.

```powershell
.\run.cmd --exclude-dir gensrc --exclude-dir addonsrc mmmcore mmmfacades
```

| 인자 | 설명 |
|---|---|
| `--resource-report <csv\|폴더>` | 생략하면 `../extension-resource-analyzer/reports` |
| `--exclude-dir <이름>` | 여러 번 줄 수 있음 |
| `--out <폴더>` | 생략하면 `reports` |
| `extension-name ...` | 분석대상 extension. 생략하면 resource-files.csv의 extension 전체 |

메모리 등 JVM 옵션은 `JAVA_FILE_DETAIL_ANALYZER_OPTS`로 넘깁니다. 예: `$env:JAVA_FILE_DETAIL_ANALYZER_OPTS='-Xmx4g'`

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상 |
| `1` | 지정한 extension이 resource-files.csv에 없음(`NOT_IN_REPORT`), 읽지 못한 `.java` 파일이 있음, 원본 리포트가 `scan_complete=false`, 또는 실행 오류 |
| `2` | 인자 오류 |

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더에 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

### `java-files.csv` (파일별 타입 종류)

대상 `.java` 파일 하나당 한 행(extension, 경로 순).

| 열 | 내용 |
|---|---|
| `extension`, `extension_relative_dir`, `relative_path`, `file_path`, `generated_source` | resource-files.csv의 값 그대로 |
| `read_status` | `OK`, `NON_UTF8`(UTF-8이 아니어서 1바이트 1문자로 읽음. 어노테이션과 선언은 ASCII라 결과에는 영향 없음), `NOT_FOUND`, `READ_ERROR`, `PARSE_ERROR` |
| `package` | package 선언 |
| `type_kind` | 위 「타입 종류」 |
| `type_name`, `type_fqn`, `type_modifiers` | 그 타입의 이름, 패키지가 붙은 이름, 수식자(`public abstract` 등) |
| `type_name_matches_file` | 타입 이름이 파일 이름과 같은지 |
| `top_level_types` | 파일 안의 최상위 타입 전체(`이름:종류`, `;` 구분) |
| `nested_type_count` | 중첩 타입·지역 클래스 수(익명 클래스는 세지 않음) |
| `annotation_count`, `distinct_annotation_count` | 파일 안의 어노테이션 사용 수와 종류 수 |
| `type_annotations` | 그 타입 선언에 붙은 어노테이션(`;` 구분) |
| `annotations` | 파일에서 쓰인 어노테이션 전체(이름순, `;` 구분) |
| `import_count` | import 선언 수 |
| `read_message` | 읽지 못한 이유 |

### `annotations.csv` (어노테이션 일람)

어노테이션 하나당 한 행. 사용 수가 많은 순, 같으면 이름순.

| 열 | 내용 |
|---|---|
| `annotation`, `simple_name` | 패키지가 붙은 이름(해결하지 못하면 쓰인 이름 그대로)과 단순 이름 |
| `resolution` | 이름 해결 방법(여러 개면 `;` 구분) |
| `declared_in` | 조사한 extension 안에 그 어노테이션 타입(`@interface`)의 선언이 있으면 `extension:relative_path`. 빈 값이면 SAP 표준이나 라이브러리 쪽 어노테이션 |
| `usage_count`, `file_count` | 사용 수, 사용한 파일 수 |
| `extension_count`, `extensions` | 사용한 extension 수와 목록(`;` 구분) |
| `target_counts` | 붙은 곳별 사용 수(`METHOD:12;TYPE:3`, 많은 순) |
| `examples` | 사용 위치 예(`extension:relative_path:줄`, 최대 3개) |

### `extension-annotations.csv`

extension과 어노테이션 조합 하나당 한 행. extension은 대상 순서(지정 순서, 전체일 때는 resource-files.csv에 나온 순서), 그 안에서는 사용 수가 많은 순입니다. 열은 `extension`, `extension_relative_dir`, `annotation`, `simple_name`, `resolution`, `usage_count`, `file_count`, `target_counts`입니다.

### `annotation-usages.csv`

어노테이션 사용 하나당 한 행(파일 순, 파일 안에서는 나온 순).

| 열 | 내용 |
|---|---|
| `extension`, `extension_relative_dir`, `relative_path`, `file_path`, `generated_source` | 파일 |
| `file_type_kind` | 그 파일의 `type_kind` |
| `line` | 줄 번호 |
| `annotation`, `simple_name`, `written` | 해결한 이름, 단순 이름, 소스에 쓰인 이름 |
| `resolution`, `candidates` | 이름 해결 방법과, `UNRESOLVED`일 때의 후보(`;` 구분) |
| `target`, `member`, `enclosing_type` | 위 「붙은 곳」 |
| `arguments` | 괄호 안의 인자(공백은 하나로 줄임, 최대 300자) |

### `imports.csv`

import 선언 하나당 한 행(파일 순, 파일 안에서는 나온 순).

| 열 | 내용 |
|---|---|
| `extension`, `extension_relative_dir`, `relative_path`, `file_path`, `generated_source` | 파일 |
| `file_type_kind` | 그 파일의 `type_kind` |
| `line` | 줄 번호 |
| `import` | 선언 그대로(`a.b.Name`, `a.b.*`, `a.b.Name.member`) |
| `kind`, `imported_type`, `simple_name`, `on_demand_of` | 위 「import」. `simple_name`은 `imported_type`의 마지막 이름 |
| `declared_in` | 조사한 파일 안의 선언 위치(`extension:relative_path`, 여러 개면 `;` 구분) |

### `imported-types.csv` (import 일람)

import한 타입 하나당 한 행(`TYPE_ON_DEMAND`는 `a.b.*` 하나당 한 행). import한 파일 수가 많은 순, 같으면 이름순. 열은 `imported_type`, `simple_name`, `kinds`, `declared_in`, `file_count`, `extension_count`, `extensions`, `examples`(`extension:relative_path:줄`, 최대 3개)입니다.

### `targets.csv`, `summary.csv`

| 파일 | 내용 |
|---|---|
| `targets.csv` | extension마다 `status`(`FOUND`, `NO_JAVA_FILES`, `NOT_IN_REPORT`), resource-files.csv 행 수, `.java` 수, 제외 폴더로 뺀 `.java` 수, 읽지 못한 파일 수, 타입 종류별 파일 수(`class`, `interface`, `enum`, `record`, `annotation`, `package-info`, `module-info`, `NONE`), 어노테이션 사용 수와 종류 수, import 선언 수(`import_declarations`) |
| `summary.csv` | 사용한 resource-files.csv, 원본의 `scan_complete`, 대상 방식(`SPECIFIED`/`ALL_IN_REPORT`), `.java` 수, 읽지 못한 파일 수, UTF-8이 아닌 파일 수, 타입 종류별 수, 어노테이션 사용 수와 종류 수, `UNRESOLVED` 사용 수, 조사 범위 안에서 선언된 어노테이션 타입 수, import 선언 수(`import_declarations`), import한 타입 종류 수(`distinct_imports`), 조사한 파일 안에 선언이 있는 import 수(`imports_declared_in_sources`), `complete`, 경고 |

## 한계

- 컴파일러가 아니라 괄호의 짝을 따라가는 정적 읽기입니다. 문법이 특이한 코드에서는 `target`이 `OTHER`가 될 수 있습니다.
- 와일드카드 import로만 들어온 어노테이션은, 조사 범위 안에 그 이름의 선언이나 단일 import가 하나도 없으면 `UNRESOLVED`가 됩니다.
- 익명 클래스와 지역 클래스 안의 어노테이션은 `LOCAL`로 셉니다(메서드인지 필드인지 나누지 않음).
- `.class` 파일이나 jar 안의 클래스, 빌드 때 생성되는 소스 중 resource-files.csv에 없는 것은 보지 않습니다.

## 테스트

```powershell
.\test.cmd
```

임시 폴더에 가짜 소스와 가짜 extension-resource-analyzer 결과를 만들어 확인합니다.
- 타입 종류(class, interface, enum, record, annotation, package-info), 수식자(`non-sealed` 포함)
- 붙은 곳: 타입, 필드, 생성자, 메서드, 파라미터, record 컴포넌트, enum 상수, 패키지, 지역(익명 클래스 포함), 타입 사용, 어노테이션 요소
- 이름 해결: 같은 파일, import, 패키지가 붙은 이름, 같은 패키지, 와일드카드 import(다른 파일의 import로 확인), java.lang, 해결 불가와 후보
- 주석, 문자열, 텍스트 블록 안의 `@`를 세지 않음, 인자 텍스트
- import: 네 가지 종류, 줄 번호, 조사한 파일 안의 선언 위치, import 일람
- MS932 파일, 없는 파일, 제외 폴더, 최신 결과 폴더 선택, 대상 상태, 원본 `scan_complete=false`, CSV 형식

## 소스 구조

```text
src/execute/
└── Execute.java                  실행 클래스: EDIT HERE 설정, 인자 처리, 콘솔 요약
src/com/sapcommerce/javafile/
├── JavaFileDetailAnalyzer.java   리포트 찾기, .java 읽기, 어노테이션 이름 해결, import 정리
├── JavaSourceScanner.java        소스 1개에서 타입 선언, 어노테이션(붙은 곳 포함), import 찾기
├── ReportWriter.java             결과 CSV 출력
└── Csv.java                      CSV 읽기(행 단위 스트리밍)/쓰기
test/com/sapcommerce/javafile/
└── JavaFileDetailAnalyzerTest.java   JUnit 없이 실행하는 테스트
```
