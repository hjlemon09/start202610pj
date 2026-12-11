# java-ancestor-analyzer

extension-resource-analyzer의 결과(`resource-files.csv`)를 입력으로, 지정한 extension의 **모든 `.java` 파일에 대해 그 파일의 클래스가 `extends`로 거슬러 올라가는 최종 부모(시조)**를 찾아 CSV로 출력합니다.

```text
extension-analyzer ──▶ extension-resource-analyzer ──(resource-files.csv)──▶ java-ancestor-analyzer
jar-decompiler ──(jars.csv + 압축해제 폴더, 선택)──────────────────────────────▶
```

```text
com.acme.facades.DefaultProductFacade > com.acme.core.AbstractProductFacade > com.acme.core.AbstractFacade
                                                                              ^ 최종 부모(root_ancestor), depth 2
```

- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.
- 소스 파일은 읽기만 합니다. 컴파일하거나 클래스를 로드하지 않습니다(JDK 클래스 확인만 예외. 아래 참고).
- (선택) jar-decompiler의 결과를 주면, 소스에 없는 부모를 jar 압축해제 폴더에서 찾아 그 위까지 따라갑니다. 아래 [jar-decompiler 결과로 jar 안까지 추적](#jar-decompiler-결과로-jar-안까지-추적) 참고.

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
- jar-decompiler 결과를 줬으면 jar 클래스도 찾습니다(같은 패키지는 3번, `.*` import는 4번 단계에서. 아래 참고).
- JDK에도 jar에도 없고 `.*` import가 없으면, 남는 가능성은 "같은 패키지의, 소스 밖(jar) 클래스"뿐이므로 `패키지.이름`으로 정합니다.
- `.*` import가 있으면 어느 쪽인지 정할 수 없으므로 `UNRESOLVED`로 두고 후보를 `unresolved_candidates`에 적습니다.

### 같은 완전한 이름이 여러 파일에 있을 때

addon의 `acceleratoraddon/web/src`와 storefront의 `web/addonsrc/<addon>`에 복사된 파일처럼, 같은 완전한 이름(FQN)이 여러 `.java`에 선언돼 있으면 **그 이름을 쓰는 파일(자식)에서 가까운 선언**을 부모로 씁니다.

1. 자식과 **같은 extension**에 있는 것 → `SAME_EXTENSION`
2. 자식의 extension이 `requires-extension`으로 의존하는 extension 중 **가장 가까운 것**(직접 의존이 1단계, 그 의존이 2단계 …) → `REQUIRED_EXTENSION`
3. 의존 경로에 하나도 없거나, 가장 가까운 단계에 여러 개면 `resource-files.csv`에서 먼저 나온 것 → `REPORT_ORDER`

어떤 규칙으로 골랐는지는 `java-ancestors.csv`의 `direct_parent_selected_by`에 적힙니다. 부모의 부모도 같은 규칙으로, 이번에는 그 부모 파일의 extension을 기준으로 고릅니다.

```text
mstorefront\web\addonsrc\mb2baddon\...\MPaidMembershipAccountValidator.java
  └ mstorefront\web\addonsrc\paidaddon\...\PaidMembershipAccountValidator.java   (SAME_EXTENSION)
mb2baddon\acceleratoraddon\web\src\...\MPaidMembershipAccountValidator.java
  └ paidaddon\acceleratoraddon\web\src\...\PaidMembershipAccountValidator.java   (REQUIRED_EXTENSION: mb2baddon → paidaddon)
```

`requires-extension`은 다음 순서로 찾습니다. 어디서 읽었는지는 `summary.csv`의 `extension_dependencies_source`에 적힙니다.

1. extension-resource-analyzer의 `summary.csv`에 적힌 `extensions_csv` 옆의 **extension-analyzer `dependencies.csv`**(선택되지 않은 extension의 의존까지 들어 있음)
2. 없으면 `resource-files.csv`에 나오는 extension 폴더마다 `extensioninfo.xml`의 `<requires-extension name="…"/>`(주석 안의 것은 무시). 이때는 리포트에 없는 extension을 거치는 간접 의존은 따라가지 못합니다.
3. 둘 다 없으면 1번(같은 extension)과 3번(`resource-files.csv` 순서) 규칙만 씁니다.

- jar 클래스의 부모가 소스로 돌아오는 경우는 jar 클래스가 어느 extension에도 속하지 않으므로 `REPORT_ORDER`로 고릅니다.
- 같은 이름이라도 파일이 다르면 다른 타입으로 봅니다. `root-ancestors.csv`, `extension-root-ancestors.csv`, `ancestor_tree.txt`에서도 따로 나옵니다(경로 열로 구분).

### 상태 값

| 값 | 의미 |
|---|---|
| `SELF` | (`root_ancestor_status`만) `extends`가 없음. 자기 자신이 최종 부모(암묵적인 `java.lang.Object` / `Enum` / `Record`는 세지 않음) |
| `SOURCE` | 분석 대상 소스(리포트의 `.java`)에 있는 타입. 최종 부모가 `SOURCE`이면 그 타입은 `extends`가 없는 소스 타입 |
| `JDK` | JDK 클래스(`java.*`, `javax.*` 등). 그 부모도 실행 중인 JDK로 끝까지 따라감(`RuntimeException` → `Exception` → `Throwable`) |
| `JAR` | jar-decompiler가 압축해제한 jar의 클래스. 그 부모도 `.class` 파일에서 읽어 끝까지 따라감(소스·JDK·다른 jar로 이어질 수 있음) |
| `EXTERNAL` | 소스에도 JDK에도(jar-decompiler 결과를 줬으면 jar에도) 없는 타입. 이름은 확실하지만 그 위는 따라갈 수 없어서 여기서 멈춤 |
| `UNRESOLVED` | 완전한 이름을 정할 수 없음(`.*` import가 여러 개 등). 쓰인 이름 그대로 |
| `CYCLE` | `extends`가 순환함(컴파일되지 않는 코드) |

- 클래스의 `extends`는 하나라서 최종 부모도 하나입니다.
- 인터페이스는 `extends`가 여러 개일 수 있으므로 최종 부모가 여러 개일 수 있습니다(`;`로 구분). `depth`는 가장 긴 경로이고, `chain`은 각 단계에서 첫 번째 부모를 따라간 경로입니다.
- `implements`는 부모 추적에 쓰지 않고 `direct_interfaces`에만 적습니다.
- SAP Commerce에서는 플랫폼 클래스 대부분이 jar로만 제공되므로, jar-decompiler 결과 없이 돌리면 커스텀 extension의 최종 부모는 보통 `EXTERNAL`(예: `de.hybris.platform.addonsupport.controllers.page.AbstractAddOnPageController`)이 됩니다. extension-resource-analyzer를 플랫폼 extension까지 포함해서 돌렸고 소스가 있으면 그 위까지 따라갑니다.

### jar-decompiler 결과로 jar 안까지 추적

`JAR_DECOMPILER_REPORT`(또는 `--jar-report`)에 jar-decompiler의 `jars.csv`, 결과 폴더, 또는 reports 폴더(최신 결과 폴더 자동 선택)를 주면 씁니다.

1. `jars.csv`에서 `status=DONE`인 jar의 `output_dir`(압축해제 폴더)를 모두 훑어 `.class`가 있는 패키지 폴더를 색인합니다. jar 안의 폴더 구조가 그대로이므로 `a.b.Foo`는 `<output_dir>/a/b/Foo.class`, 멤버 타입 `a.b.Foo.Inner`는 `a/b/Foo$Inner.class`로 찾습니다. `META-INF/` 아래(멀티릴리스 jar의 `META-INF/versions/…`)는 보지 않습니다.
2. 찾은 클래스의 부모는 디컴파일한 `.java`가 아니라 **`.class` 파일 헤더**(상위 클래스, 인터페이스)에서 읽습니다. 디컴파일 결과보다 정확하고, jar-decompiler를 `DECOMPILE=false`(압축해제만)로 돌린 결과로도 됩니다.
3. 부모 이름은 소스 → JDK → jar 순으로 찾고, 위로 끝까지 따라갑니다. jar 클래스가 다시 소스의 클래스를 상속하면 소스로 돌아옵니다.
4. 결과 파일의 경로는 디컴파일한 `.java`(바깥 클래스의 것. 멤버 타입은 그 안에 있음)이고, 없으면 `.class`입니다.

- 같은 클래스가 여러 jar에 있으면(버전 다른 라이브러리 등) `jars.csv` 순서로 먼저 나온 jar의 것을 쓰고 `jar-duplicate-classes.csv`에 적습니다. 실제 실행 시 클래스로더가 고르는 jar와 다를 수 있습니다.
- 우선순위는 소스 > JDK > jar입니다. 같은 이름이 jar와 JDK에 다 있으면(`xml-apis.jar`의 `javax.xml.*` 등) JDK로 봅니다.
- `jars.csv`의 `DONE` 이외 행(`BROKEN_JAR` 등)과 output 폴더가 없는 행은 쓰지 않고 경고에 개수를 적습니다.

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
static final String JAR_DECOMPILER_REPORT = null;   // (선택) 예: "../jar-decompiler/reports". null이면 jar를 찾지 않음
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
| `--jar-report <jars.csv\|폴더>` | jar-decompiler 결과. 생략하면 쓰지 않음 |
| `extension-name ...` | 결과를 낼 extension. 생략하면 resource-files.csv의 extension 전체 |

메모리 등 JVM 옵션은 `JAVA_ANCESTOR_ANALYZER_OPTS`로 넘깁니다. 예: `$env:JAVA_ANCESTOR_ANALYZER_OPTS='-Xmx2g'`
`.java`를 5,000개 읽을 때마다, jar 압축해제 폴더를 500개 훑을 때마다 진행 상황을 출력합니다. 콘솔에는 `root_ancestor_status`별 개수도 나옵니다.

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상 |
| `1` | 지정한 extension이 resource-files.csv에 없음(`NOT_IN_REPORT`), 읽지 못한 `.java`가 있음, 원본 리포트가 `scan_complete=false`, 읽지 못한 jar `.class`가 있음, 또는 실행 오류 |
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
| `direct_parent_file_path` | 직접 부모의 파일 경로: `SOURCE`이면 그 `.java`, `JAR`이면 디컴파일한 `.java`(없으면 `.class`). 그 밖에는 비어 있음 |
| `direct_parent_selected_by` | 직접 부모의 이름이 여러 파일에 선언돼 있을 때 고른 규칙: `SAME_EXTENSION`, `REQUIRED_EXTENSION`, `REPORT_ORDER`([같은 완전한 이름이 여러 파일에 있을 때](#같은-완전한-이름이-여러-파일에-있을-때)). 중복이 없으면 비어 있음 |
| `direct_interfaces` | `implements`한 타입(`;` 구분) |
| `root_ancestor`, `root_ancestor_status` | **최종 부모**와 그 상태. `extends`가 없으면 자기 자신과 `SELF` |
| `root_ancestor_kind` | 최종 부모의 종류. `SOURCE`/`SELF`/`JAR`일 때만 |
| `root_ancestor_extension` | 최종 부모가 소스(`SOURCE`/`SELF`)일 때 그 extension |
| `root_ancestor_jar` | 최종 부모가 `JAR`일 때 그 jar(`jars.csv`의 `jar_relative_path`) |
| `root_ancestor_relative_path`, `root_ancestor_file_path` | 최종 부모의 경로. 소스이면 extension 기준 경로와 resource-files.csv의 `file_path`, `JAR`이면 압축해제 폴더 기준 경로와 디컴파일한 `.java`(없으면 `.class`)의 경로. `JDK`·`EXTERNAL`·`UNRESOLVED`·`CYCLE`이면 비어 있음 |
| `depth` | 최종 부모까지의 `extends` 단계 수(직접 부모 = 1) |
| `chain` | 자신부터 최종 부모까지의 경로(` > ` 구분) |
| `unresolved_candidates` | `UNRESOLVED`일 때 가능한 완전한 이름 후보(`;` 구분) |
| `generated_source`, `original_extension` | 이 파일이 빌드 때 다른 extension에서 복사된 것인지와 그 원본 extension. `relative_path`가 `web/addonsrc/<ext>/` 또는 `web/commonwebsrc/<ext>/`로 시작하면 `TRUE`와 `<ext>`, 아니면 `FALSE`와 빈 값(resource-files.csv와 같은 규칙) |

### 그 밖의 파일

| 파일 | 내용 |
|---|---|
| `root-ancestors.csv` | 최종 부모마다 한 행: 상태, (소스·`JAR`이면) 종류·extension 또는 jar·경로·파일 경로, 자손 파일 수, 자손이 있는 extension 수와 목록, 최대 `depth`, 타입 이름 예(최대 5개). 자손이 많은 순. `SELF`(자손 없음)는 나오지 않음. 마지막 `root_ancestor_generated_source`, `root_ancestor_original_extension`은 최종 부모의 `.java`에 대한 `generated_source`/`original_extension`(소스가 아니면 빈 값) |
| `extension-root-ancestors.csv` | `root-ancestors.csv`를 **extension별로** 나눈 것. 아래 참고 |
| `ancestor_tree.txt` | 최종 부모마다 자손들을 트리로 그린 텍스트. 아래 참고 |
| `duplicate-types.csv` | 같은 완전한 이름이 여러 파일에 선언된 경우 그 파일들과 `report_order`(resource-files.csv 순서, 1부터). 어느 것을 쓸지는 자식마다 다르므로 `java-ancestors.csv`의 `direct_parent_file_path`, `direct_parent_selected_by`를 봅니다. 파일마다 `generated_source`, `original_extension`(`java-ancestors.csv`와 같음)으로 복사본을 구분할 수 있음 |
| `jar-duplicate-classes.csv` | (jar-decompiler 결과를 줬을 때) 여러 jar에 있는 클래스와 그 jar들. `used=true`인 것으로 추적. 부모 추적 중에 찾아본 클래스만 나옴 |
| `targets.csv` | extension마다 `status`(`FOUND`, `NO_JAVA_FILES`, `NOT_IN_REPORT`), resource-files.csv 행 수, `.java` 수, 제외 폴더로 뺀 `.java` 수 |
| `summary.csv` | 사용한 resource-files.csv, 원본의 `scan_complete`, 색인한 `.java`·타입 수, 읽기 오류 수, 중복 이름 수, `requires-extension`을 읽은 곳(`extension_dependencies_source`)과 의존 수, `direct_parent_selected_by.*`별 파일 수, 상태별 수, `root_ancestor_status`별 수, jar 관련 수(`jars_indexed`, `jars_skipped`, `jar_package_folders`, `jar_classes_found`, `jar_duplicate_classes`, `jar_class_read_errors`), 최대 `depth`, `complete`, 경고 |

### `extension-root-ancestors.csv` (extension별 통계)

결과를 낸 extension마다, 그 extension의 파일만 세어 최종 부모별로 한 행. extension 이름순, 그 안에서는 자손이 많은 순. `SELF`(부모 없음)는 행으로 나오지 않고 `extension_self_files`에만 셉니다.

| 열 | 내용 |
|---|---|
| `extension`, `extension_relative_dir` | 대상 extension |
| `extension_type_files` | 그 extension에서 타입을 읽은 파일 수(`status=OK`) |
| `extension_files_with_parent`, `extension_self_files` | 그중 `extends`가 있는 파일 수, 없는 파일 수 |
| `root_ancestor` ~ `root_ancestor_file_path` | 최종 부모와 그 상태·종류·extension·jar·경로(`java-ancestors.csv`와 같은 의미) |
| `root_in_same_extension` | 최종 부모가 이 extension 안의 소스이면 `true` |
| `descendant_files` | 이 extension에서 이 최종 부모를 가진 파일 수 |
| `share_percent` | `descendant_files` / `extension_files_with_parent` × 100(소수 첫째 자리). 인터페이스는 최종 부모가 여러 개일 수 있어서 합이 100을 넘을 수 있음 |
| `max_depth`, `examples` | 이 extension 안에서의 최대 `depth`, 타입 이름 예(최대 5개) |
| `root_ancestor_generated_source`, `root_ancestor_original_extension` | 최종 부모의 `.java`가 복사본인지와 그 원본 extension(`root-ancestors.csv`와 같음) |

### `ancestor_tree.txt` (최종 부모별 자손 트리)

`root-ancestors.csv`의 최종 부모마다(같은 순서), 대상 extension의 파일 중 그 최종 부모를 가진 자손들을 트리로 그립니다. CSV와 같은 폴더에 UTF-8(BOM), CRLF로 씁니다.

```text
====================================================================================================
[1/11] com.acme.core.BaseService  descendant_files=2  max_depth=2
====================================================================================================
* com.acme.core.BaseService  [SOURCE | class | core]  C:\...\core\src\com\acme\core\BaseService.java
├── * com.acme.core.ProductService  [SOURCE | class | core]  C:\...\ProductService.java
│   └── * com.acme.facades.DefaultProductService  [SOURCE | class | facades]  C:\...\DefaultProductService.java
└── com.acme.facades.MissingInSources  [JAR | class | bin/ext/addonsupport/lib/addonsupport.jar]  C:\...\MissingInSources.class
    └── * com.acme.facades.SamePkgExternal  [SOURCE | class | facades]  C:\...\SamePkgExternal.java
```

- 한 줄이 타입 하나입니다: 완전한 이름, `[상태 | 종류 | extension 또는 jar]`, 파일 경로(`root_ancestor_file_path`와 같은 규칙. `JDK`·`EXTERNAL`·`UNRESOLVED`이면 없음).
- `*`: 결과를 낸 파일(대상 extension)의 대표 타입. `*`가 없는 줄은 자손까지 가는 길에 있는 중간 타입입니다(jar 안의 클래스, 대상이 아닌 extension의 소스, JDK 클래스).
- 각 자손은 자신부터 그 최종 부모까지의 경로로 매답니다. 같은 부모 아래의 자식은 이름순입니다.
- 인터페이스처럼 부모가 여러 개라 같은 최종 부모까지 길이 여럿이면, 선언 순서로 먼저 찾은 길 하나만 씁니다.
- 순환(`CYCLE`)이면 최종 부모 줄에 순환이 시작되는 소스 파일 경로를 보여 줍니다.

## 한계

- 컴파일러가 아니라 선언부만 읽는 간이 파서입니다. 문법 오류가 있는 파일은 잘못 읽을 수 있습니다.
- 상속받은 멤버 타입(`extends Parent.Inner`에서 `Inner`가 `Parent`의 부모에 선언된 경우)은 찾지 못하고 `UNRESOLVED`가 됩니다.
- 같은 이름이 여러 파일에 있으면 자식 파일의 extension과 `requires-extension`으로 하나를 고릅니다. 실제 빌드의 클래스패스를 재현하는 것은 아니며, 정할 수 없으면 `resource-files.csv` 순서로 고릅니다(`REPORT_ORDER`).
- JDK 클래스는 **이 도구를 실행한 JDK(21)** 기준입니다.
- jar 압축해제 폴더를 처음에 모두 훑으므로, SAP Commerce 전체를 압축해제한 결과라면 그 단계에 시간이 걸립니다.

## 테스트

```powershell
.\test.cmd
```

임시 폴더에 Java 소스와 가짜 extension-resource-analyzer 결과를 만들어 확인합니다.
- 파서: 주석, 문자열, 텍스트 블록, 제네릭, 어노테이션, 멤버/로컬/익명 클래스
- 이름 찾기: import, 같은 패키지, `.*`, JDK, `java.lang`, 멤버 타입
- extension을 넘는 체인, 인터페이스(부모 여러 개), JDK 부모를 끝까지 추적, jar 부모(`EXTERNAL`), `UNRESOLVED` 후보, 순환, 중복, `package-info`, 읽기 오류, 제외 폴더
- addon 복사본: storefront `web/addonsrc`의 복사본은 같은 extension의 복사본을, addon 원본은 `requires-extension`으로 이어진 원본을 부모로 고르는지(간접 의존, 의존 경로 없음 포함). `dependencies.csv`와 `extensioninfo.xml`(주석 무시) 두 경우
- jar-decompiler 결과: `javac`로 만든 클래스를 jar-decompiler와 같은 폴더 구조로 놓고, jar 두 개를 넘는 체인, jar → JDK, jar → 소스로 돌아오는 체인, `.*` import와 같은 패키지의 jar 클래스, 멤버 타입(`$`), 인터페이스 헤더, 여러 jar에 있는 클래스, `META-INF/versions` 제외, `DONE`이 아닌 jar 제외
- CSV, `ancestor_tree.txt`(중간 타입이 소스·JDK·jar인 트리, 부모가 여러 개인 인터페이스, 순환)

추가로 JDK 21의 `java.util`, `java.util.concurrent`, `java.io` 소스 290개로 돌려서, 결과를 리플렉션(`getSuperclass()` 등)과 비교해 287개 타입의 직접 부모와 최종 부모가 모두 일치하는 것을 확인했습니다. `.class` 헤더 읽기는 JDK 21의 `java.base`, `java.desktop`, `java.sql`, `java.net.http` 모듈 클래스 12,930개로 리플렉션과 비교해 종류와 부모가 모두 일치했습니다.

## 소스 구조

```text
src/execute/
└── Execute.java                 실행 클래스: EDIT HERE 설정, 인자 처리, 콘솔 요약
src/com/sapcommerce/ancestor/
├── AncestorAnalyzer.java        리포트 찾기, .java 읽기·색인, 파일별 결과
├── JavaSourceParser.java        선언부 파서(package, import, 타입, extends/implements)
├── TypeResolver.java            이름 → 완전한 이름, 최종 부모 추적(JDK는 리플렉션, jar는 .class 헤더)
├── JarClassIndex.java           jar-decompiler 결과(jars.csv, 압축해제 폴더) 색인과 .class 헤더 읽기
├── ReportWriter.java            결과 CSV와 ancestor_tree.txt 출력
└── Csv.java                     CSV 읽기(행 단위 스트리밍)/쓰기
test/com/sapcommerce/ancestor/
└── AncestorAnalyzerTest.java    JUnit 없이 실행하는 테스트
```
