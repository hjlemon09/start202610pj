# java-ancestor-analyzer

extension-resource-analyzer의 결과(`resource-files.csv`)를 입력으로, 지정한 extension의 **모든 `.java` 파일에 대해 그 파일의 클래스가 `extends`로 거슬러 올라가는 최종 부모(시조)**를 찾아 CSV로 출력합니다.

```text
extension-analyzer ──▶ extension-resource-analyzer ──(resource-files.csv)──▶ java-ancestor-analyzer
```

```text
com.acme.facades.DefaultProductFacade > com.acme.core.AbstractProductFacade > com.acme.core.AbstractFacade
                                                                              ^ 최종 부모(root_ancestor), depth 2
```

- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.
- 소스 파일은 읽기만 합니다. 컴파일하거나 클래스를 로드하지 않습니다(JDK 클래스 확인만 예외. 아래 참고).

## 동작

1. `resource-files.csv`의 `.java` 행을 **모두**(지정한 extension만이 아니라 리포트에 있는 전체) 읽어서 타입 선언을 색인합니다. 부모가 다른 extension에 있어도 따라가기 위해서입니다.
2. 각 파일의 선언부만 읽습니다: `package`, `import`, `class` / `interface` / `enum` / `record` / `@interface` 선언(멤버 타입 포함)과 그 `extends` / `implements`.
   주석, 문자열, 텍스트 블록, 메서드 본문, 익명 클래스, 로컬 클래스는 건너뜁니다. `extends Foo<Bar>`의 제네릭과 타입 어노테이션은 떼어냅니다.
3. 결과를 낼 파일마다 **대표 타입**(파일 이름과 같은 이름의 최상위 타입. 없으면 첫 최상위 타입)의 `extends`를 완전한 이름(FQN)으로 바꾸고, 부모가 분석 대상 소스에 있으면 그 부모의 `extends`를 다시 따라가는 식으로 끝까지 올라갑니다.

### 이름을 찾는 순서

Java 언어 규칙과 같은 순서입니다.

1. 둘러싼 클래스의 멤버 타입
2. 같은 파일의 타입, 단일 import(`import a.b.Foo;`)
3. 같은 패키지
4. on-demand import(`import a.b.*;`)
5. `java.lang`

분석 대상 소스에 없으면, 실행 중인 JDK에 그 클래스가 있는지만 확인합니다(플랫폼 클래스로더에만 묻기 때문에 분석 대상 애플리케이션의 클래스는 로드하지 않습니다).
- JDK에도 없고 `.*` import가 없으면, 남는 가능성은 "같은 패키지의, 소스 밖(jar) 클래스"뿐이므로 `패키지.이름`으로 정합니다.
- `.*` import가 있으면 어느 쪽인지 정할 수 없으므로 `UNRESOLVED`로 두고 후보를 `unresolved_candidates`에 적습니다.

### 상태 값

| 값 | 의미 |
|---|---|
| `SELF` | (`root_ancestor_status`만) `extends`가 없음. 자기 자신이 최종 부모(암묵적인 `java.lang.Object` / `Enum` / `Record`는 세지 않음) |
| `SOURCE` | 분석 대상 소스(리포트의 `.java`)에 있는 타입. 최종 부모가 `SOURCE`이면 그 타입은 `extends`가 없는 소스 타입 |
| `JDK` | JDK 클래스(`java.*`, `javax.*` 등). 그 부모도 실행 중인 JDK로 끝까지 따라감(`RuntimeException` → `Exception` → `Throwable`) |
| `EXTERNAL` | 소스에도 JDK에도 없는 타입(주로 SAP Commerce 플랫폼 jar). 이름은 확실하지만 그 위는 따라갈 수 없어서 여기서 멈춤 |
| `UNRESOLVED` | 완전한 이름을 정할 수 없음(`.*` import가 여러 개 등). 쓰인 이름 그대로 |
| `CYCLE` | `extends`가 순환함(컴파일되지 않는 코드) |

- 클래스의 `extends`는 하나라서 최종 부모도 하나입니다.
- 인터페이스는 `extends`가 여러 개일 수 있으므로 최종 부모가 여러 개일 수 있습니다(`;`로 구분). `depth`는 가장 긴 경로이고, `chain`은 각 단계에서 첫 번째 부모를 따라간 경로입니다.
- `implements`는 부모 추적에 쓰지 않고 `direct_interfaces`에만 적습니다.
- SAP Commerce에서는 플랫폼 클래스 대부분이 jar로만 제공되므로, 커스텀 extension의 최종 부모는 보통 `EXTERNAL`(예: `de.hybris.platform.addonsupport.controllers.page.AbstractAddOnPageController`)이 됩니다. extension-resource-analyzer를 플랫폼 extension까지 포함해서 돌렸고 소스가 있으면 그 위까지 따라갑니다.

## 실행

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다. 이클립스에서는 이 폴더를 프로젝트로 가져와(`.project`, `.classpath` 포함) `execute.Execute`를 Java Application으로 실행하면 됩니다. JRE System Library는 JavaSE-21이어야 합니다.

```java
static final String[] TARGET_EXTENSIONS = {          // 결과를 낼 extension. 비워 두면 resource-files.csv의 extension 전체
        "mmmcore", "mmmfacades",                     //   (부모 추적에는 지정과 관계없이 리포트의 모든 .java를 씀)
};
static final String RESOURCE_REPORT = "../extension-resource-analyzer/reports"; // resource-files.csv, 결과 폴더, 또는 reports 폴더
static final String[] EXCLUDED_DIRS = {};            // 예: "gensrc", "testsrc". 이 이름의 폴더 아래 .java는 결과에서 제외
static final String OUT_DIR = "reports";
```

- `RESOURCE_REPORT`에 reports 폴더를 주면 그 안의 `yyyyMMdd_HHmmss_…` 결과 폴더 중 가장 최신 것을 씁니다.
- `EXCLUDED_DIRS`로 뺀 파일은 결과에만 안 나오고, 부모 추적용 색인에는 들어갑니다.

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
| `--exclude-dir <이름>` | 여러 번 줄 수 있음 |
| `--out <폴더>` | 생략하면 `reports` |
| `extension-name ...` | 결과를 낼 extension. 생략하면 resource-files.csv의 extension 전체 |

메모리 등 JVM 옵션은 `JAVA_ANCESTOR_ANALYZER_OPTS`로 넘깁니다. 예: `$env:JAVA_ANCESTOR_ANALYZER_OPTS='-Xmx2g'`
`.java`를 5,000개 읽을 때마다 진행 상황을 출력합니다.

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상 |
| `1` | 지정한 extension이 resource-files.csv에 없음(`NOT_IN_REPORT`), 읽지 못한 `.java`가 있음, 원본 리포트가 `scan_complete=false`, 또는 실행 오류 |
| `2` | 설정/인자 오류 |

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더에 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

### `java-ancestors.csv` (본 결과)

대상 `.java` 파일 하나당 한 행(extension, 경로 순).

| 열 | 내용 |
|---|---|
| `extension`, `extension_relative_dir`, `relative_path`, `file_path` | resource-files.csv의 값 그대로 |
| `status`, `detail` | `OK`, `NO_TYPE`(타입 선언이 없음. 예: `package-info.java`), `READ_ERROR`(파일을 읽지 못함)와 그 상세 |
| `package`, `type_name`, `fqn`, `kind` | 대표 타입. `kind`: `class` / `interface` / `enum` / `record` / `annotation` |
| `direct_parent`, `direct_parent_status` | `extends`한 타입의 완전한 이름과 상태(인터페이스는 여러 개, `;` 구분) |
| `direct_interfaces` | `implements`한 타입(`;` 구분) |
| `root_ancestor`, `root_ancestor_status` | **최종 부모**와 그 상태. `extends`가 없으면 자기 자신과 `SELF` |
| `root_ancestor_kind`, `root_ancestor_extension`, `root_ancestor_relative_path`, `root_ancestor_file_path` | 최종 부모가 소스(`SOURCE`/`SELF`)일 때 그 종류, extension, extension 기준 경로, 파일 경로(resource-files.csv의 `file_path`). `JDK`·`EXTERNAL`·`UNRESOLVED`·`CYCLE`이면 비어 있음 |
| `depth` | 최종 부모까지의 `extends` 단계 수(직접 부모 = 1) |
| `chain` | 자신부터 최종 부모까지의 경로(` > ` 구분) |
| `unresolved_candidates` | `UNRESOLVED`일 때 가능한 완전한 이름 후보(`;` 구분) |

### 그 밖의 파일

| 파일 | 내용 |
|---|---|
| `root-ancestors.csv` | 최종 부모마다 한 행: 상태, (소스이면) 종류·extension·경로·파일 경로, 자손 파일 수, 자손이 있는 extension 수와 목록, 최대 `depth`, 타입 이름 예(최대 5개). 자손이 많은 순. `SELF`(자손 없음)는 나오지 않음 |
| `duplicate-types.csv` | 같은 완전한 이름이 여러 파일에 선언된 경우 그 파일들. `used=true`인 것(resource-files.csv에서 먼저 나온 것)으로 추적 |
| `targets.csv` | extension마다 `status`(`FOUND`, `NO_JAVA_FILES`, `NOT_IN_REPORT`), resource-files.csv 행 수, `.java` 수, 제외 폴더로 뺀 `.java` 수 |
| `summary.csv` | 사용한 resource-files.csv, 원본의 `scan_complete`, 색인한 `.java`·타입 수, 읽기 오류 수, 중복 이름 수, 상태별 수, `root_ancestor_status`별 수, 최대 `depth`, `complete`, 경고 |

## 한계

- 컴파일러가 아니라 선언부만 읽는 간이 파서입니다. 문법 오류가 있는 파일은 잘못 읽을 수 있습니다.
- 상속받은 멤버 타입(`extends Parent.Inner`에서 `Inner`가 `Parent`의 부모에 선언된 경우)은 찾지 못하고 `UNRESOLVED`가 됩니다.
- 같은 이름이 여러 파일에 있으면 하나만 씁니다(`duplicate-types.csv`).
- JDK 클래스는 **이 도구를 실행한 JDK(21)** 기준입니다.

## 테스트

```powershell
.\test.cmd
```

임시 폴더에 Java 소스와 가짜 extension-resource-analyzer 결과를 만들어 확인합니다.
- 파서: 주석, 문자열, 텍스트 블록, 제네릭, 어노테이션, 멤버/로컬/익명 클래스
- 이름 찾기: import, 같은 패키지, `.*`, JDK, `java.lang`, 멤버 타입
- extension을 넘는 체인, 인터페이스(부모 여러 개), JDK 부모를 끝까지 추적, jar 부모(`EXTERNAL`), `UNRESOLVED` 후보, 순환, 중복, `package-info`, 읽기 오류, 제외 폴더
- CSV

추가로 JDK 21의 `java.util`, `java.util.concurrent`, `java.io` 소스 290개로 돌려서, 결과를 리플렉션(`getSuperclass()` 등)과 비교해 287개 타입의 직접 부모와 최종 부모가 모두 일치하는 것을 확인했습니다.

## 소스 구조

```text
src/execute/
└── Execute.java                 실행 클래스: EDIT HERE 설정, 인자 처리, 콘솔 요약
src/com/sapcommerce/ancestor/
├── AncestorAnalyzer.java        리포트 찾기, .java 읽기·색인, 파일별 결과
├── JavaSourceParser.java        선언부 파서(package, import, 타입, extends/implements)
├── TypeResolver.java            이름 → 완전한 이름, 최종 부모 추적(JDK는 리플렉션)
├── ReportWriter.java            결과 CSV 출력
└── Csv.java                     CSV 읽기(행 단위 스트리밍)/쓰기
test/com/sapcommerce/ancestor/
└── AncestorAnalyzerTest.java    JUnit 없이 실행하는 테스트
```
