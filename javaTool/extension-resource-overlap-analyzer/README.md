# extension-resource-overlap-analyzer

대상 extension과 그 extension이 의존하는 extension 사이에서, **파일 이름이 완전히 같은 리소스**의 목록을 CSV로 출력합니다.

- 비교는 파일 이름 전체(확장자 포함)로 하고 **대소문자는 무시**합니다. `base_en.properties`와 `BASE_EN.PROPERTIES`는 같고, `home.jsp`와 `home.jspx`는 다릅니다. 폴더 위치는 보지 않습니다.
- 의존 extension은 **직접 의존과 간접 의존을 모두** 봅니다(대상의 `requires-extension` 경로에 있는 extension 전체). 행마다 `depth`(직접 의존 = 1)와 `route`를 적습니다.
- 의존관계와 경로는 extension-dependency-tree-analyzer, 파일 목록은 extension-resource-analyzer의 결과 CSV에서 읽습니다. SAP 폴더는 읽지 않습니다.
- **extension의 절대 경로도 확인합니다.** 파일의 절대 경로(`file_path`)가 의존 트리에 나오는 그 extension의 절대 경로 폴더 아래에 있을 때만 그 extension의 파일로 봅니다. 같은 이름의 extension이 다른 폴더(옛 복사본, deprecated 폴더 등)에도 있어 `resource-files.csv`에 함께 나와도 섞이지 않습니다.
- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.

```text
extension-dependency-tree-analyzer ──(route-ends.csv, targets.csv)──┐
extension-resource-analyzer ──(resource-files.csv)──────────────────┴──▶ extension-resource-overlap-analyzer
```

| 입력 | 쓰는 것 |
|---|---|
| extension-dependency-tree-analyzer `dependency-routes.csv`(없으면 `route-ends.csv`) | 대상 extension의 의존 extension과 경로, 그리고 각 extension의 절대 경로 폴더(`absolute_path`, `levelN_absolute_path`). 깊이 1이 직접 의존, 2 이상이 간접 의존. 같은 extension에 이르는 경로가 여러 개면 가장 짧은 것(같은 길이면 먼저 나온 것). 이름 뒤의 표시 ` (custom)` 등은 뗌. `route-ends.csv`를 지정해도 같은 폴더에 `dependency-routes.csv`가 있으면 그것을 씀 |
| 같은 폴더의 `targets.csv` | 대상 extension의 `relative_path`(폴더 조건에 씀). 없으면 `dependency-routes.csv`의 `relative_path` |
| 같은 폴더의 `summary.csv` | `inputs_complete=false`, `routes_DEPTH_LIMIT`이 0이 아니면 경고 |
| extension-resource-analyzer `resource-files.csv` | `extension`, `extension_relative_dir`, `file_path`, `relative_path`, `file_name`, `file_extension`, `generated_source`. 대상과 그 의존 extension의 행만 읽음 |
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
static final String RESOURCE_REPORT = "../extension-resource-analyzer/reports";
// 대상 extension의 조건. 1과 2를 둘 다 쓰면 두 조건을 모두 만족하는 extension만 대상
static final String[] TARGET_EXTENSIONS = {      // 1. extension 이름. 비워 두면 이름 조건 없음
        "mmmcore", "mmmstorefront",
};
static final String[] TARGET_SCOPES = {          // 2. 이 폴더 아래의 extension만. 비워 두면 폴더 조건 없음
        "bin/custom",                            //    "bin/custom", "bin/modules", "bin/platform" 중에서 선택
};
static final String[] EXCLUDED_FILE_NAMES = DEFAULT_EXCLUDED_NAMES; // 비교하지 않을 파일 이름. 모두 비교하려면 {}
static final String[] EXCLUDED_DIRS = DEFAULT_EXCLUDED_DIRS;        // 이 이름의 폴더 아래 파일은 비교하지 않음
static final boolean INCLUDE_GENERATED_SOURCES = false;             // true: 빌드 복사본도 비교
static final boolean OUTPUT_ALL_RESOURCES = true;                   // true: all-resources.csv도 출력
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
| `--scope <폴더>` | `bin/custom`, `bin/modules`, `bin/platform`. 여러 번 줄 수 있음 |
| `--exclude-name <파일 이름>` | 비교하지 않을 파일 이름을 추가. 여러 번 줄 수 있음 |
| `--exclude-dir <폴더 이름>` | 이 이름의 폴더 아래 파일을 비교하지 않음. 여러 번 줄 수 있음 |
| `--no-default-excludes` | 아래 기본 제외 목록을 쓰지 않음 |
| `--include-generated` | 빌드 복사본도 비교 |
| `--no-all-resources` | `all-resources.csv`를 출력하지 않음 |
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

모든 extension에 있어 항상 겹치는 파일과 빌드 산출물은 기본으로 비교하지 않습니다. 목록은 [Execute.java](src/execute/Execute.java)의 `DEFAULT_EXCLUDED_NAMES`, `DEFAULT_EXCLUDED_DIRS`에 있습니다.

| 종류 | 기본값 |
|---|---|
| 파일 이름(대소문자 무시) | `extensioninfo.xml`, `project.properties`, `buildcallbacks.xml`, `external-dependencies.xml`, `unmanaged-dependencies.txt`, `.classpath`, `.project`, `.springBeans`, `.pmd`, `.checkstyle`, `.gitignore` |
| 폴더 이름(경로의 어느 단계든, 대소문자 무시) | `classes`, `testclasses`, `eclipsebin`, `.settings` |
| 빌드 복사본 | `web/addonsrc/…`, `web/commonwebsrc/…`, `generated_source`=`TRUE`. 다른 extension(AddOn 등)의 파일을 복사한 것이라 겹치는 것이 당연하기 때문 |

## 절대 경로 확인

- extension마다 의존 트리의 절대 경로 폴더(대상은 `absolute_path`, 경로의 extension은 `levelN_absolute_path`)를 씁니다.
- `resource-files.csv`의 행 중 `extension` 이름은 같지만 `file_path`가 그 폴더 아래가 아닌 행은 비교하지 않습니다. 건수와 폴더를 `summary.csv`의 경고와 `files_in_other_folders`에 남깁니다.
- 비교는 구분자(`\`, `/`)와 대소문자를 무시합니다.
- 절대 경로를 알 수 없는 extension(예전 결과, `route-ends.csv`만 있는 경우의 경로 중간 extension)은 이름으로만 비교하고 경고합니다.

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더를 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

### `overlaps.csv` (본 결과)

겹치는 파일 한 쌍당 한 행입니다. 같은 이름의 파일이 한쪽에 여러 개 있으면 조합마다 한 행씩 씁니다. 순서는 대상 extension, 의존 extension(깊이 순, 같은 깊이는 경로 CSV에 먼저 나온 순), 대상 파일(`resource-files.csv` 순)입니다.

| 열 | 내용 |
|---|---|
| `overlap_file_name`, `file_extension` | 겹치는 파일 이름(대상 쪽의 표기)과 파일 확장자 |
| `target_extension`, `target_extension_relative_dir`, `target_extension_absolute_path` | 대상 extension과 그 폴더(`HYBRIS_HOME` 기준), 절대 경로 폴더(의존 트리의 값) |
| `target_relative_path`, `target_file_path` | 대상 쪽 파일의 extension 기준 경로와 절대 경로 |
| `dependency_extension`, `dependency_extension_relative_dir`, `dependency_extension_absolute_path` | 의존 extension과 그 폴더, 절대 경로 폴더 |
| `dependency_relative_path`, `dependency_file_path` | 의존 쪽 파일의 extension 기준 경로와 절대 경로 |
| `dependency_type` | `DIRECT`(`depth` 1) / `INDIRECT`(`depth` 2 이상) |
| `depth` | 대상에서 의존 extension까지의 단계 수. 직접 의존은 `1`. 경로가 여러 개면 가장 짧은 경로의 단계 수 |
| `route` | 대상에서 의존 extension까지를 ` > `로 이은 경로. 예: `shop > shopfacades > commerceservices` |

### `all-resources.csv` (전체 리소스와 겹침 여부)

대상 extension과 그 의존 extension의 **모든 파일**을, 비교했는지와 겹치는지를 붙여 한 행씩 씁니다. `overlaps.csv`에 아무것도 나오지 않을 때 어디서 빠졌는지 확인하는 데 씁니다. 대상마다 대상 자신의 파일(`TARGET`) 다음에 의존 extension의 파일(`DEPENDENCY`, 깊이 순)이 나옵니다. 같은 의존 extension이 여러 대상에 나오면 대상마다 다시 씁니다(대상이 많으면 파일이 커지므로 `--no-all-resources`로 끌 수 있음).

| 열 | 내용 |
|---|---|
| `target_extension` | 대상 extension |
| `role` | `TARGET`(대상 자신의 파일) / `DEPENDENCY`(의존 extension의 파일) |
| `extension`, `extension_absolute_path` | 그 파일의 extension과, 의존 트리의 절대 경로 폴더 |
| `depth`, `route` | 대상은 `0`과 자기 이름. 의존 extension은 `overlaps.csv`와 같음 |
| `file_name`, `file_extension`, `relative_path`, `file_path` | `resource-files.csv`의 값 |
| `compare_status` | `COMPARED`(비교함), `OTHER_FOLDER`(이름은 같지만 `extension_absolute_path` 밖의 파일), `GENERATED_SOURCE`(빌드 복사본), `EXCLUDED_NAME`(제외 파일 이름), `EXCLUDED_DIR`(제외 폴더 아래) |
| `overlap` | `TRUE`/`FALSE`. `COMPARED`이고 상대쪽에 같은 이름의 `COMPARED` 파일이 있으면 `TRUE` |
| `overlap_with` | `TARGET` 행은 같은 이름의 파일이 있는 의존 extension(`;` 구분), `DEPENDENCY` 행은 대상 extension |

- 대상의 파일이 모두 `OTHER_FOLDER`라면, 의존 트리의 절대 경로(`extension_absolute_path`)와 `resource-files.csv`의 `file_path`가 서로 다른 폴더를 가리키는 것입니다(예: 다른 PC나 다른 `HYBRIS_HOME`에서 만든 결과).
- 대상이나 의존 extension이 `resource-files.csv`에 아예 없으면 이 파일에도 행이 없습니다. `targets.csv`의 `status`와 `dependencies_without_files`를 보세요.

### `targets.csv`, `summary.csv`

| 파일 | 내용 |
|---|---|
| `targets.csv` | 대상마다 폴더, 절대 경로 폴더, `status`(`FOUND` / `NOT_IN_TREE` / `NO_RESOURCE_FILES`), 비교한 의존 extension 수, 겹침이 있는 의존 extension 수, 겹치는 파일 이름 수, `overlaps.csv` 행 수, 파일 목록이 없어 비교하지 못한 의존 extension(`NOT_FOUND`인 extension 포함) |
| `summary.csv` | 사용한 입력, 대상 조건, 제외 목록, 빌드 복사본 포함 여부, `all-resources.csv` 출력 여부와 행 수, 대상 수, 겹침이 있는 대상 수, 전체 행 수, 다른 폴더라서 비교하지 않은 파일 수(`files_in_other_folders`), `inputs_complete`, `complete`, 경고 |

## 한계

- 이름만 비교합니다. 내용이 같은지, 실제로 덮어쓰거나 가리는지는 보지 않습니다.
- 의존관계는 `requires-extension`만 봅니다. `level30`보다 깊은 extension은 보지 않습니다(`summary.csv`에 경고).
- `resource-files.csv`에 없는 extension(조사하지 않았거나 extension-analyzer가 찾지 못한 것)은 비교하지 못하고 `targets.csv`에 남깁니다.

## 테스트

```powershell
.\test.cmd
```

임시 폴더에 두 도구의 가짜 결과를 만들어 확인합니다: 직접/간접 의존과 경로, 같은 이름의 다른 폴더 extension 제외(구분자 `\` 포함), `route-ends.csv`만 있을 때 이름으로만 비교하는 경고, `all-resources.csv`의 비교 상태와 겹침 여부, 대소문자 무시, 확장자가 다른 파일은 불일치, 기본 제외(파일 이름, 폴더), 빌드 복사본 제외와 포함, 파일 목록이 없는 의존 extension, 폴더 조건(`bin/` 생략 포함), 이름 조건, 둘 다 쓸 때, `NOT_IN_TREE`, 잘못된 폴더 조건.
