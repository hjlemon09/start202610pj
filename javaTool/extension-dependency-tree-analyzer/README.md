# extension-dependency-tree-analyzer

extension마다 `requires-extension` 의존관계를 **끝까지(최대 30계층) 따라가서**, 트리(TXT)와 경로 일람(CSV), 트리에 속한 extension의 목록(CSV)으로 출력합니다.

```text
extension-analyzer ──(extension-activation.csv, dependencies.csv)──▶ extension-dependency-tree-analyzer
```

- extension-analyzer의 결과 CSV만 읽습니다. SAP 폴더를 새로 분석하지 않습니다.
- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.

| 입력 | 쓰는 것 |
|---|---|
| `extension-activation.csv` | 대상 extension 전체(활성이 아닌 것 포함), `selection_status`, `relative_dir`, `xml_path`(절대 경로 폴더는 그 부모 폴더) |
| `dependencies.csv` | 같은 폴더에서 읽음. 직접 의존(`source_extension` → `dependency_extension`)과 대상을 찾았는지(`status`) |
| `summary.csv` | 있으면 `scan_complete=false`일 때 경고 |

## 따라가는 방법

시작 extension의 직접 의존이 `level1`, 그 의존이 `level2`, … 입니다. 갈래마다 끝까지 따라가고, **경로 수에 상한은 없습니다**(마름모 모양 의존이 많으면 수십만 행이 될 수 있음).

경로는 다음에서 끝나고, 그 이유를 `end_reason`에 적습니다.

| `end_reason` | 끝난 이유 | 마지막 `level` |
|---|---|---|
| `LEAF` | 마지막 extension에 의존이 더 없음 | 그 extension |
| `NOT_FOUND` | 의존 대상을 extension-analyzer가 찾지 못함 | 찾지 못한 이름 |
| `CYCLE` | 의존 대상이 이미 같은 경로에 있음(순환) | 다시 나온 이름 |
| `DEPTH_LIMIT` | `level30`의 extension에 의존이 더 있음. 그 아래는 따라가지 않음 | `level30` |

### 표시 `(custom)`, `(standard)`, `(deprecated)`

TXT와 CSV의 extension 이름 뒤에, 그 extension의 **절대 경로**(`xml_path`의 부모 폴더)를 보고 괄호로 표시를 붙입니다.

| 절대 경로 | 표시 |
|---|---|
| `bin/custom`을 포함 | `custom` |
| `bin/modules` 또는 `bin/platform`을 포함 | `standard` |
| `deprecated`를 포함(대소문자 무시) | `deprecated`를 덧붙임 |

예: `mmmcore (custom)`, `commerceservices (standard)`, `oldaddon (standard, deprecated)`, `myext (custom, deprecated)`. 어느 쪽에도 해당하지 않으면 `deprecated`만 붙거나 표시가 없습니다. 찾지 못한 extension(`NOT_FOUND`)은 경로가 없으므로 표시가 없습니다. 폴더 구분자(`\`, `/`)와 대소문자는 구별하지 않습니다.

- 같은 의존이 `dependencies.csv`에 두 번 있으면 한 번만 씁니다. 의존 순서는 `dependencies.csv`의 순서(선언 순서)입니다.
- 대상 조건은 **시작 extension**에만 적용합니다. 의존을 따라갈 때는 폴더나 활성 여부와 관계없이 모든 extension을 따라갑니다.

## 실행

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다.

```java
static final String EXTENSION_REPORT = "../extension-analyzer/reports";
// 대상(시작) extension의 조건. 1과 2를 둘 다 쓰면 두 조건을 모두 만족하는 extension만 대상
static final String[] TARGET_EXTENSIONS = {      // 1. extension 이름을 직접 지정. 비워 두면 이름 조건 없음
        "mmmcore", "mmmocc",
};
static final String[] TARGET_SCOPES = {          // 2. 이 폴더 아래의 extension만 대상. 비워 두면 폴더 조건 없음
        "bin/custom",                            //    "bin/custom", "bin/modules", "bin/platform" 중에서 선택
};
static final boolean ONLY_ACTIVE_EXTENSIONS = false; // true: 활성 extension만 대상(아래 설명)
static final String OUT_DIR = "reports";
```

- `ONLY_ACTIVE_EXTENSIONS = true`이면 `selection_status`가 `EXPLICIT`/`AUTOLOAD`/`PLATFORM`/`DEPENDENCY`인 활성 extension만 시작 extension으로 씁니다(1, 2와 함께 쓰면 모두 만족하는 것만). 활성 extension이 요구하는 extension은 SAP가 함께 활성화하므로, 따라가서 나오는 extension도 활성 extension입니다(찾지 못한 `NOT_FOUND` 제외).
- 두 조건을 모두 비워 두면 `extension-activation.csv`의 extension 전체가 대상입니다.
- 폴더 조건은 extension의 `relative_dir`이 그 폴더 아래인지로 봅니다(예: `bin/custom`이면 `bin/custom/shop`, `bin/custom/a/b/shopcore`).
- `TARGET_EXTENSIONS`에 적은 이름이 `extension-activation.csv`에 없으면 `targets.csv`에 `NOT_IN_REPORT`로 나오고 종료 코드 1을 돌려줍니다.

```powershell
.\run.cmd
```

### 2. 명령행 인자로 실행

인자를 하나라도 주면 `EDIT HERE` 설정은 **모두 무시**됩니다.

```powershell
.\run.cmd --scope bin/custom --scope bin/modules
```

```powershell
.\run.cmd mmmcore mmmocc
```

| 인자 | 설명 |
|---|---|
| `--extension-report <csv\|폴더>` | 생략하면 `../extension-analyzer/reports` |
| `--scope <폴더>` | `bin/custom`, `bin/modules`, `bin/platform`(앞의 `bin/`은 생략 가능). 여러 번 줄 수 있음 |
| `--only-active` | 활성 extension만 대상 |
| `--out <폴더>` | 생략하면 `reports` |
| `extension-name ...` | 대상 extension 이름 |

메모리 등 JVM 옵션은 `EXTENSION_DEPENDENCY_TREE_ANALYZER_OPTS`로 넘깁니다.

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상 |
| `1` | extension-analyzer 결과가 `scan_complete=false`, 지정한 이름이 결과에 없음, 또는 실행 오류 |
| `2` | 인자 오류(알 수 없는 폴더 조건 등) |

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더에 만듭니다.

### `dependency-tree.txt`

대상 extension마다 트리를 그립니다(UTF-8, CRLF). 같은 extension이 여러 갈래에 나오면 나올 때마다 그 아래를 모두 펼칩니다.

```text
1. shop (custom)  bin/custom/shop  [EXPLICIT]
    ├── shopfacades (custom, deprecated)
    │   └── commerceservices (standard)
    │       └── core (standard)
    ├── commerceservices (standard)
    │   └── core (standard)
    └── ghost  [NOT_FOUND]
```

첫 줄은 `번호. 이름 (표시)  relative_dir  [selection_status]`입니다. 그 아래 트리는 반각 공백 4칸 들여씁니다. 번호는 대상(시작) extension의 순서(1부터, `targets.csv`의 `FOUND` 행 순서와 같음)이고, 트리 사이에는 빈 줄이 있습니다. 경로가 `LEAF` 외의 이유로 끝난 곳에는 `[NOT_FOUND]`, `[CYCLE]`, `[DEPTH_LIMIT]`을 붙입니다.

### `dependency-routes.csv`

경로(시작에서 끝까지) 하나당 한 행. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

| 열 | 내용 |
|---|---|
| `extension_no` | 시작 extension의 번호. TXT의 `번호.`, `targets.csv`의 `extension_no`와 같음 |
| `extension` | 시작 extension(이름 뒤에 표시. 예: `mmmcore (custom)`) |
| `relative_path` | 시작 extension의 폴더(`HYBRIS_HOME` 기준, `extension-activation.csv`의 `relative_dir`) |
| `absolute_path` | 시작 extension의 절대 경로 폴더(`xml_path`의 부모 폴더) |
| `level1` … `level30` | 경로의 extension(이름 뒤에 표시). 경로가 짧으면 나머지는 빈 값 |
| `levelN_relative_path`, `levelN_absolute_path` | 각 `levelN` 바로 뒤에 붙는 그 extension의 폴더(`HYBRIS_HOME` 기준, `relative_dir`)와 절대 경로 폴더(`xml_path`의 부모 폴더). 찾지 못한 extension(`NOT_FOUND`)과 빈 `level`은 빈 값. 열 순서는 `level1`, `level1_relative_path`, `level1_absolute_path`, `level2`, … |
| `depth` | 채운 `level` 수. 의존이 없는 extension은 `0`(행 하나, `level`은 모두 빈 값) |
| `end_reason` | 위 「따라가는 방법」 |

### `route-ends.csv`

`dependency-routes.csv`와 같은 경로를 같은 순서로, 경로 하나당 한 행씩 씁니다. 경로를 한 칸에 이어 쓰고 경로의 맨 끝 extension을 따로 적으므로, 조사 대상 extension이 결국 어디에 닿는지 바로 볼 수 있습니다. 형식(UTF-8 BOM, CRLF, 모든 값에 따옴표)은 같습니다.

| 열 | 내용 |
|---|---|
| `extension_no` | 시작 extension의 번호(`dependency-routes.csv`와 같음) |
| `extension` | 조사 대상(시작) extension(이름 뒤에 표시) |
| `relative_path`, `absolute_path` | 시작 extension의 폴더와 절대 경로 폴더(`dependency-routes.csv`와 같음) |
| `route` | 시작 extension부터 경로의 맨 끝까지를 ` > `로 이은 것. 예: `shop (custom) > commerceservices (standard) > core (standard)` |
| `route_end` | 경로의 맨 끝 extension(`route`의 마지막 이름). 의존이 없는 extension은 자기 자신 |
| `route_end_relative_path`, `route_end_absolute_path` | 맨 끝 extension의 폴더와 절대 경로 폴더. 찾지 못한 extension(`NOT_FOUND`)은 빈 값 |
| `end_reason` | 경로가 끝난 이유(`dependency-routes.csv`와 같음). `NOT_FOUND`이면 맨 끝은 찾지 못한 이름, `CYCLE`이면 다시 나온 이름, `DEPTH_LIMIT`이면 `level30`의 extension |

### `route-related-custom.csv`

시작 extension이 **자신 이외의** `bin/custom` extension에 의존하는지(`is-related-to-custom(per original extension)`)와, 경로마다 거기에 나오는 그런 extension(`related_extension`)을 적습니다. **경로 하나 × 그 경로에 나오는 다른 `bin/custom` extension 하나**가 한 행입니다. 형식(UTF-8 BOM, CRLF, 모든 값에 따옴표)은 같습니다.

| 열 | 내용 |
|---|---|
| `extension_no`, `extension`, `relative_path`, `absolute_path` | 시작 extension의 정보. `route-ends.csv`와 같음 |
| `selection_status` | 시작 extension의 선택 상태. extension-analyzer의 `extension-activation.csv`의 값 그대로(`EXPLICIT`, `AUTOLOAD`, `PLATFORM`, `DEPENDENCY`, `NOT_SELECTED`, `UNKNOWN`) |
| `is-related-to-custom(per original extension)` | **시작 extension마다 하나의 값**(그 extension의 모든 행이 같음). 자신 이외의 `bin/custom` extension이 나오는 경로가 하나라도 있으면 `TRUE`, 전혀 없으면 `FALSE` |
| `route`, `route_end`, `route_end_relative_path`, `route_end_absolute_path`, `end_reason` | 경로 정보. `route-ends.csv`와 같음 |
| `related_extension` | **그 행의 경로**에 나오는, 자신 이외의 `bin/custom` extension의 이름(표시 없이 이름만). 그 경로에 없으면 빈 값 |
| `related_route` | `route` 중 시작 extension부터 `related_extension`까지의 부분(` > `로 이음, 이름 뒤에 표시). `related_extension`이 없으면 빈 값 |
| `related_extension_relative_path`, `related_extension_absolute_path` | `related_extension`의 폴더와 절대 경로 폴더. 없으면 빈 값 |

- `bin/custom`인지는 표시 `(custom)`과 같은 기준(절대 경로)으로 봅니다.
- 시작 extension은 `bin/custom`에 있어도 세지 않습니다. 순환(`CYCLE`)으로 경로 끝에 다시 나와도 마찬가지입니다.
- 한 경로에 해당하는 extension이 여러 개면 경로에 나온 순서대로 행이 나뉩니다. 같은 extension은 한 번만 씁니다.
- 해당하는 extension이 없는 경로도 한 행으로 씁니다. 따라서 `is-related-to-custom(per original extension)`가 `TRUE`이고 `related_extension`이 빈 행도 있습니다(다른 경로에는 있다는 뜻).

예:

| `route` | `is-related-to-custom(per original extension)` | `related_extension` | `related_route` |
|---|---|---|---|
| `shop (custom) > shopfacades (custom) > core (standard)` | `TRUE` | `shopfacades` | `shop (custom) > shopfacades (custom)` |
| `shop (custom) > core (standard)` | `TRUE` | (빈 값) | (빈 값) |
| `shopfacades (custom) > core (standard)` | `FALSE` | (빈 값) | (빈 값) |

### `tree-extensions.csv`

시작 extension의 트리에 속한 **모든 extension을 중복 없이** 뽑은 목록입니다. **시작 extension 하나 × 그 트리에 속한 extension 하나**가 한 행입니다. 형식(UTF-8 BOM, CRLF, 모든 값에 따옴표)은 같습니다. 한 extension의 목록만 보려면 `extension` 열을 필터링합니다.

| 열 | 내용 |
|---|---|
| `extension_no`, `extension` | 시작 extension의 번호와 이름(이름 뒤에 표시). `route-ends.csv`와 같음 |
| `relative_path`, `absolute_path` | 시작 extension의 폴더와 절대 경로 폴더. `route-ends.csv`와 같음 |
| `tree_extension` | 트리에 속한 extension(이름 뒤에 표시). 직접 의존과 간접 의존을 모두 포함 |
| `selection_status` | `tree_extension`의 선택 상태(`extension-activation.csv`의 값 그대로). 찾지 못한 의존이면 `NOT_FOUND` |
| `tree_extension_relative_path`, `tree_extension_absolute_path` | `tree_extension`의 폴더와 절대 경로 폴더. `NOT_FOUND`이면 빈 값 |
| `min_depth` | 시작 extension에서 가장 가까운 단계 수. 직접 의존이면 `1` |
| `shortest_route` | 시작 extension부터 `tree_extension`까지의 가장 짧은 경로(표시 없이 이름만 ` > `로 이음). 길이가 같은 경로가 여러 개면 먼저 선언된 쪽 |

- 행 순서는 시작 extension의 번호순이고, 그 안에서는 `min_depth`가 작은 순입니다.
- 시작 extension 자신은 넣지 않습니다(순환으로 다시 나와도 마찬가지). 의존이 없는 extension은 행이 없습니다.
- 트리와 같이 `level30`까지만 봅니다.
- `targets.csv`의 `reachable_extension_count`와 행 수가 같습니다. 단, 시작 extension이 순환에 들어 있으면 `reachable_extension_count`는 자신도 세므로 1 많습니다.

### `all-routes.csv`

대상 extension의 **모든 경로**를 경로 하나당 한 행으로, 시작점, 경로, 끝점, 단계 수를 한 파일에 모은 것입니다. 경로와 행 순서는 `dependency-routes.csv`, `route-ends.csv`와 같고, 형식(UTF-8 BOM, CRLF, 모든 값에 따옴표)도 같습니다.

| 열 | 내용 |
|---|---|
| `extension_no` | 시작 extension의 번호(`dependency-routes.csv`와 같음) |
| `route_start` | 시작 extension(이름 뒤에 표시) |
| `route_start_relative_path`, `route_start_absolute_path` | 시작 extension의 폴더와 절대 경로 폴더 |
| `route_start_selection_status` | 시작 extension의 선택 상태(`extension-activation.csv`의 값 그대로) |
| `route` | 시작 extension부터 경로의 맨 끝까지를 ` > `로 이은 것(이름 뒤에 표시) |
| `route_end` | 경로의 맨 끝 extension(이름 뒤에 표시). 의존이 없는 extension은 자기 자신 |
| `route_end_relative_path`, `route_end_absolute_path` | 맨 끝 extension의 폴더와 절대 경로 폴더. 찾지 못한 extension이면 빈 값 |
| `route_end_selection_status` | 맨 끝 extension의 선택 상태. 찾지 못한 extension이면 `NOT_FOUND` |
| `depth` | 시작 extension에서 맨 끝까지의 단계 수. 직접 의존에서 끝나면 `1`, 의존이 없는 extension은 `0` |
| `end_reason` | 경로가 끝난 이유(`dependency-routes.csv`와 같음) |

- 경로는 맨 끝까지 간 것만 씁니다. `a > b > c`이면 중간까지인 `a > b`는 따로 행을 만들지 않습니다. 중간 extension까지의 단계 수는 `tree-extensions.csv`의 `min_depth`(가장 가까운 것)를 보세요.
- 모든 extension을 대상으로 하려면 `TARGET_EXTENSIONS`와 `TARGET_SCOPES`를 비우고 `ONLY_ACTIVE_EXTENSIONS = false`로 실행합니다.
- 행 수는 `summary.csv`의 `routes`와 같습니다. 1,048,575를 넘으면 Excel에서는 뒷부분이 보이지 않습니다.

### `targets.csv`, `summary.csv`

| 파일 | 내용 |
|---|---|
| `targets.csv` | 대상 extension마다 번호(`extension_no`, `NOT_IN_REPORT`는 빈 값), 표시(`label`, 괄호 없이), `status`(`FOUND`/`NOT_IN_REPORT`), 선택 상태, 경로, 경로 수, 최대 깊이, `end_reason`별 경로 수, 따라가서 나온 extension 종류 수 |
| `summary.csv` | 사용한 입력, 대상 조건, 대상 수, 전체 경로 수, `end_reason`별 경로 수, 최대 깊이, `complete`, 경고 |

## 한계

- 경로 수에 상한이 없으므로 대상이 많고 의존이 깊으면 실행 시간이 길고 결과 파일이 커집니다. 처음에는 `TARGET_EXTENSIONS`나 `TARGET_SCOPES`로 대상을 좁혀서 크기를 확인하세요.
- `requires-extension`만 따라갑니다. `load-prior-to`나 AddOn 설치 관계는 보지 않습니다.
- extension-analyzer가 파싱하지 못한 `extensioninfo.xml`의 의존은 없습니다(`scan_complete=false`로 경고).

## 테스트

```powershell
.\test.cmd
```

임시 폴더에 가짜 extension-analyzer 결과를 만들어 확인합니다: 최신 결과 폴더 선택, 표시(`custom`, `standard`, `deprecated`, Windows 구분자, 대소문자), 이름 조건, 폴더 조건(`bin/` 생략 포함), 두 조건을 함께 쓸 때, 활성 extension만, 트리 텍스트, 경로별 행(`LEAF`, `NOT_FOUND`, `CYCLE`, 30계층의 `DEPTH_LIMIT`), 중복 의존, 의존이 없는 extension, 경로 열, 경로별 `bin/custom` extension(`route-related-custom.csv`), 트리에 속한 extension 목록(`tree-extensions.csv`), 모든 경로의 시작점, 끝점, 단계 수(`all-routes.csv`), 헤더, summary, 알 수 없는 폴더 조건.

## 소스 구조

```text
src/execute/
└── Execute.java                        실행 클래스: EDIT HERE 설정, 인자 처리, 콘솔 요약
src/com/sapcommerce/deptree/
├── ExtensionDependencyTree.java        입력 읽기, 대상 고르기, 의존 따라가기, 트리와 경로 출력
├── ReportWriter.java                   targets.csv, summary.csv 출력
├── ReportLocator.java                  입력 CSV 찾기(최신 결과 폴더 선택), summary.csv 읽기
└── Csv.java                            CSV 읽기(스트리밍)/쓰기
test/com/sapcommerce/deptree/
└── ExtensionDependencyTreeTest.java    JUnit 없이 실행하는 테스트
```
