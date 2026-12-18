# extension-resource-overlap-analyzer

대상 extension과 그 extension이 의존하는 extension 사이에서, **파일 이름이 완전히 같은 리소스**의 목록을 CSV로 출력합니다.

- 비교는 파일 이름 전체(확장자 포함)로 하고 **대소문자는 무시**합니다. `base_en.properties`와 `BASE_EN.PROPERTIES`는 같고, `home.jsp`와 `home.jspx`는 다릅니다. 폴더 위치는 보지 않습니다.
- 의존 extension은 **직접 의존과 간접 의존을 모두** 봅니다(대상의 `requires-extension` 경로에 있는 extension 전체). 행마다 `depth`(직접 의존 = 1)와 `route`를 적습니다.
- 의존관계와 경로는 extension-dependency-tree-analyzer, 파일 목록은 extension-resource-analyzer의 결과 CSV에서 읽습니다. SAP 폴더는 읽지 않습니다.
- **extension의 절대 경로도 확인합니다.** 파일의 절대 경로(`file_path`)가 의존 트리에 나오는 그 extension의 절대 경로 폴더 아래에 있을 때만 그 extension의 파일로 봅니다. 같은 이름의 extension이 다른 폴더(옛 복사본, deprecated 폴더 등)에도 있어 `resource-files.csv`에 함께 나와도 섞이지 않습니다.
- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.

```text
extension-dependency-tree-analyzer ──(route-ends.csv, targets.csv)──┐
extension-resource-analyzer ──(resource-files.csv)──────────────────┤
extension-analyzer ──(extension-activation.csv)─────────────────────┴──▶ extension-resource-overlap-analyzer
```

| 입력 | 쓰는 것 |
|---|---|
| extension-dependency-tree-analyzer `dependency-routes.csv`(없으면 `route-ends.csv`) | 대상 extension의 의존 extension과 경로, 그리고 각 extension의 절대 경로 폴더(`absolute_path`, `levelN_absolute_path`). 깊이 1이 직접 의존, 2 이상이 간접 의존. 같은 extension에 이르는 경로가 여러 개면 가장 짧은 것(같은 길이면 먼저 나온 것). 이름 뒤의 표시 ` (custom)` 등은 뗌. `route-ends.csv`를 지정해도 같은 폴더에 `dependency-routes.csv`가 있으면 그것을 씀 |
| 같은 폴더의 `targets.csv` | 대상 extension의 `relative_path`(폴더 조건에 씀). 없으면 `dependency-routes.csv`의 `relative_path` |
| 같은 폴더의 `summary.csv` | `inputs_complete=false`, `routes_DEPTH_LIMIT`이 0이 아니면 경고 |
| extension-resource-analyzer `resource-files.csv` | `extension`, `extension_relative_dir`, `file_path`, `relative_path`, `file_name`, `file_extension`, `generated_source`. 대상과 그 의존 extension의 행만 읽음 |
| extension-analyzer `extension-activation.csv` | 대상과 의존 extension의 `selection_status`(`EXPLICIT`/`AUTOLOAD`/`PLATFORM`/`DEPENDENCY`/`NOT_SELECTED`/`UNKNOWN`). 같은 이름의 행이 여러 개면 `xml_path`의 폴더가 의존 트리의 절대 경로 폴더와 같은 행을 씀(없으면 첫 행, 경고). 찾지 못하면 경고하고 `resource-files.csv`의 `selection_status` 열을 씀 |
| 같은 폴더의 `summary.csv` | `scan_complete=false`, `accelerator_resource_only=true`면 경고 |

각 입력은 CSV 파일, 결과 폴더, 또는 그 도구의 `reports` 폴더(가장 최근 결과 폴더를 자동 선택)로 지정합니다.

## 실행 순서

1. extension-dependency-tree-analyzer를 실행합니다. 대상 extension이 시작 extension에 들어가야 합니다. `levelN_absolute_path` 열이 있는 버전(2026-12-18 이후)의 결과여야 경로 중간의 extension까지 절대 경로를 확인합니다.
2. extension-resource-analyzer를 **`--accelerator-only` 없이** 실행합니다. 대상과 의존 extension 모두의 파일이 있어야 합니다. 활성이 아닌 extension까지 비교하려면 `--all-extensions`로 실행합니다.
3. 이 도구를 실행합니다.

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다.

```java
static final String DEPENDENCY_TREE_REPORT = "../extension-dependency-tree-analyzer/reports";
static final String EXTENSION_REPORT = "../extension-analyzer/reports";   // selection_status
static final String RESOURCE_REPORT = "../extension-resource-analyzer/reports";
// 대상 extension의 조건. 1과 2를 둘 다 쓰면 두 조건을 모두 만족하는 extension만 대상
static final String[] TARGET_EXTENSIONS = {      // 1. extension 이름. 비워 두면 이름 조건 없음
        "mmmcore", "mmmstorefront",
};
static final String[] TARGET_SCOPES = {          // 2. 이 폴더 아래의 extension만. 비워 두면 폴더 조건 없음
        "bin/custom",                            //    "bin/custom", "bin/modules", "bin/platform" 중에서 선택
};
static final String[] EXCLUDED_FILE_NAMES = {}; // 비교하지 않을 파일 이름(기본: 없음)
static final String[] EXCLUDED_DIRS = {};       // 이 이름의 폴더 아래 파일은 비교하지 않음(기본: 없음)
static final boolean INCLUDE_GENERATED_SOURCES = true; // false: 빌드 복사본은 비교하지 않음
static final String OUT_DIR = "reports";
```

- 두 조건을 모두 비워 두면 경로 CSV의 시작 extension 전체가 대상입니다(나온 순서).
- 폴더 조건은 대상 extension의 `relative_path`가 그 폴더 아래인지로 봅니다(앞의 `bin/`은 생략 가능).
- 이름은 대소문자를 무시합니다. 경로 CSV에 없는 이름은 `targets.csv`에 `NOT_IN_TREE`로 나옵니다(의존을 알 수 없으므로 비교하지 않음).

```powershell
.\run.cmd
```

### 2. 명령행 인자로 실행

인자를 하나라도 주면 `EDIT HERE` 설정은 **모두 무시**됩니다.

```powershell
.\run.cmd --scope bin/custom
```

```powershell
.\run.cmd mmmcore mmmstorefront
```

| 인자 | 설명 |
|---|---|
| `--dependency-tree-report <csv\|폴더>` | 생략하면 `../extension-dependency-tree-analyzer/reports` |
| `--resource-report <csv\|폴더>` | 생략하면 `../extension-resource-analyzer/reports` |
| `--extension-report <csv\|폴더>` | extension-analyzer의 `extension-activation.csv`. 생략하면 `../extension-analyzer/reports` |
| `--scope <폴더>` | `bin/custom`, `bin/modules`, `bin/platform`. 여러 번 줄 수 있음 |
| `--exclude-name <파일 이름>` | 비교하지 않을 파일 이름을 추가. 여러 번 줄 수 있음 |
| `--exclude-dir <폴더 이름>` | 이 이름의 폴더 아래 파일을 비교하지 않음. 여러 번 줄 수 있음 |
| `--exclude-generated` | 빌드 복사본(`web/addonsrc/…`, `web/commonwebsrc/…`, `generated_source`=`TRUE`)은 비교하지 않음 |
| `--out <폴더>` | 생략하면 `reports` |
| `extension-name ...` | 대상 extension 이름 |

JVM 옵션은 `EXTENSION_RESOURCE_OVERLAP_ANALYZER_OPTS`로 넘깁니다.

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상 |
| `1` | 입력이 불완전(`inputs_complete=false`, `scan_complete=false`), 대상이 경로 CSV에 없음(`NOT_IN_TREE`), 대상이나 의존 extension의 파일 목록이 없음, 또는 실행 오류. 실행 오류가 아니면 CSV는 저장합니다 |
| `2` | 인자 오류(알 수 없는 폴더 조건 등) |

## 비교하지 않는 파일

**기본으로는 제외하는 파일이 없습니다.** 대상과 의존 extension의 `resource-files.csv`에 있는 모든 파일(빌드 복사본 포함)을 비교합니다. 따라서 `extensioninfo.xml`, `project.properties`처럼 모든 extension에 있는 파일도 겹침으로 나옵니다. 빼고 싶은 것만 지정합니다.

| 종류 | 지정 방법 |
|---|---|
| 파일 이름(대소문자 무시) | `EXCLUDED_FILE_NAMES`, `--exclude-name <파일 이름>`. 예: `extensioninfo.xml`, `project.properties`, `buildcallbacks.xml`, `.classpath`, `.project` |
| 폴더 이름(경로의 어느 단계든, 대소문자 무시) | `EXCLUDED_DIRS`, `--exclude-dir <폴더 이름>`. 예: `classes`, `testclasses`, `eclipsebin` |
| 빌드 복사본(`web/addonsrc/…`, `web/commonwebsrc/…`, `generated_source`=`TRUE`) | `INCLUDE_GENERATED_SOURCES = false`, `--exclude-generated`. 다른 extension(AddOn 등)의 파일을 복사한 것이라 겹치는 것이 당연할 때 |

다음은 지정과 관계없이 비교하지 않습니다(이 도구가 그 extension의 파일로 보지 않거나, 볼 수 없는 것).
- 의존 트리의 절대 경로 폴더 밖에 있는 같은 이름 extension의 파일(아래 「절대 경로 확인」)
- extension-resource-analyzer가 일람하지 않은 파일(그 도구의 `EXCLUDED_DIRS`, 안쪽 extension 폴더, 링크)

## 절대 경로 확인

- extension마다 의존 트리의 절대 경로 폴더(대상은 `absolute_path`, 경로의 extension은 `levelN_absolute_path`)를 씁니다.
- `resource-files.csv`의 행 중 `extension` 이름은 같지만 `file_path`가 그 폴더 아래가 아닌 행은 비교하지 않습니다. 건수와 폴더를 `summary.csv`의 경고와 `files_in_other_folders`에 남깁니다.
- 비교는 구분자(`\`, `/`)와 대소문자를 무시합니다.
- 절대 경로를 알 수 없는 extension(예전 결과, `route-ends.csv`만 있는 경우의 경로 중간 extension)은 이름으로만 비교하고 경고합니다.

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더를 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

### `overlaps.csv` (본 결과)

대상 extension의 **모든 파일**을 씁니다.

- 같은 이름의 파일을 가진 의존 extension이 있으면 겹치는 파일 한 쌍당 한 행(`match`=`TRUE`)입니다. 같은 이름의 파일이 한쪽에 여러 개 있으면 조합마다 한 행씩 씁니다.
- 없으면(또는 지정한 제외로 비교하지 않았으면) 그 파일 한 행(`match`=`FALSE`)이고, 의존 extension 쪽 열은 빈 값입니다.
- 순서는 대상 extension, 대상 파일(`resource-files.csv` 순), 의존 extension(깊이 순, 같은 깊이는 경로 CSV에 먼저 나온 순)입니다.

| 열 | 내용 |
|---|---|
| `overlap_file_name`, `file_extension` | 대상 쪽 파일 이름과 파일 확장자 |
| `match` | `TRUE`: 이 행의 의존 extension에 같은 이름의 파일이 있음. `FALSE`: 같은 이름의 파일을 가진 의존 extension이 없음 |
| `compare_status` | `COMPARED`, 또는 지정한 제외로 비교하지 않은 이유(`GENERATED_SOURCE`, `EXCLUDED_NAME`, `EXCLUDED_DIR`). 기본 설정에서는 모두 `COMPARED` |
| `target_extension`, `target_extension_relative_dir`, `target_extension_absolute_path` | 대상 extension과 그 폴더(`HYBRIS_HOME` 기준), 절대 경로 폴더(의존 트리의 값) |
| `target_selection_status` | 대상 extension의 `selection_status`(extension-analyzer). 활성이면 `EXPLICIT`/`AUTOLOAD`/`PLATFORM`/`DEPENDENCY` |
| `target_relative_path`, `target_file_path` | 대상 쪽 파일의 extension 기준 경로와 절대 경로 |
| `dependency_extension`, `dependency_extension_relative_dir`, `dependency_extension_absolute_path` | 의존 extension과 그 폴더, 절대 경로 폴더 |
| `dependency_selection_status` | 의존 extension의 `selection_status`(`match`=`FALSE`인 행은 빈 값) |
| `dependency_relative_path`, `dependency_file_path` | 의존 쪽 파일의 extension 기준 경로와 절대 경로 |
| `dependency_type` | `DIRECT`(`depth` 1) / `INDIRECT`(`depth` 2 이상) |
| `depth` | 대상에서 의존 extension까지의 단계 수. 직접 의존은 `1`. 경로가 여러 개면 가장 짧은 경로의 단계 수 |
| `route` | 대상에서 의존 extension까지를 ` > `로 이은 경로. 예: `shop > shopfacades > commerceservices` |

### `targets.csv`, `summary.csv`

| 파일 | 내용 |
|---|---|
| `targets.csv` | 대상마다 폴더, 절대 경로 폴더, `selection_status`, `status`(`FOUND` / `NOT_IN_TREE` / `NO_RESOURCE_FILES`), 비교한 의존 extension 수, 겹침이 있는 의존 extension 수, 겹치는 파일 이름 수, `overlaps.csv` 행 수, 파일 목록이 없어 비교하지 못한 의존 extension(`NOT_FOUND`인 extension 포함) |
| `summary.csv` | 사용한 입력(`extension_activation_csv` 포함), 대상 조건, 제외 목록, 빌드 복사본 포함 여부, 대상 수, 겹침이 있는 대상 수, 전체 행 수, 다른 폴더라서 비교하지 않은 파일 수(`files_in_other_folders`), `overlaps.csv`의 전체 행 수(`overlaps_csv_rows`)와 그중 `match`=`TRUE`인 행 수(`overlap_rows`), `inputs_complete`, `complete`, 경고 |

## 한계

- 이름만 비교합니다. 내용이 같은지, 실제로 덮어쓰거나 가리는지는 보지 않습니다.
- 의존관계는 `requires-extension`만 봅니다. `level30`보다 깊은 extension은 보지 않습니다(`summary.csv`에 경고).
- `resource-files.csv`에 없는 extension(조사하지 않았거나 extension-analyzer가 찾지 못한 것)은 비교하지 못하고 `targets.csv`에 남깁니다.

## 테스트

```powershell
.\test.cmd
```

임시 폴더에 세 도구의 가짜 결과를 만들어 확인합니다: 직접/간접 의존과 경로, `selection_status`(같은 이름의 행이 여러 개일 때 폴더로 고름, extension-analyzer 결과가 없을 때의 경고), 같은 이름의 다른 폴더 extension 제외(구분자 `\` 포함), `route-ends.csv`만 있을 때 이름으로만 비교하는 경고, `overlaps.csv`의 `match`와 비교 상태, `selection_status`(같은 이름이 여러 개일 때 폴더로 고름, extension-analyzer 결과가 없을 때), 대소문자 무시, 확장자가 다른 파일은 불일치, 지정한 제외(파일 이름, 폴더), 빌드 복사본 포함과 제외, 파일 목록이 없는 의존 extension, 폴더 조건(`bin/` 생략 포함), 이름 조건, 둘 다 쓸 때, `NOT_IN_TREE`, 잘못된 폴더 조건.
