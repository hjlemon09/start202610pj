# extension-resource-analyzer

SAP Commerce의 **조사대상 extension 안에 있는 모든 파일**의 파일 경로와 파일 확장자를 CSV로 일람하는 도구입니다(리소스 전수조사).

- 기본은 **활성 extension만** 조사합니다. 활성 여부는 extension-analyzer의 **최신 결과**(`extensions.csv`)로 판단합니다.
- `ONLY_ACTIVE_EXTENSIONS = false`(인자 `--all-extensions`)로 바꾸면 활성 여부와 관계없이 extension-analyzer가 **발견한 모든 extension**(`extension-activation.csv`)을 조사합니다.
- `ACCELERATOR_RESOURCE_ONLY = true`(인자 `--accelerator-only`)로 바꾸면 **Accelerator 화면 리소스(jsp, less, css, js 등)가 있는 extension만** 리포트에 출력합니다. 자세한 내용은 [Accelerator 리소스가 있는 extension만 출력](#accelerator-리소스가-있는-extension만-출력)을 보세요.
- SAP Commerce 폴더는 읽기만 합니다. 심볼릭 링크와 정션은 따라가지 않습니다.
- Java 21, 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.

## 다른 도구와의 관계

```text
extension-analyzer ──(reports/<최신>/extensions.csv: 활성 extension)──▶ extension-resource-analyzer ──(resource-files.csv 등)
```

| 앞 단계 결과 | 쓰는 곳 |
|---|---|
| `extensions.csv` | 활성 extension 이름과 폴더(`relative_dir`, 없으면 `xml_path`의 상위 폴더). `selection_status`, `reason`, `selected_by`, `core_module`, `web_module`, `platform_extension`은 `resource-files.csv`에 그대로 옮겨 적음 |
| `summary.csv` | `hybris_home`(`relative_dir`의 기준), `scan_complete`(`false`면 오류로 멈춤), `selection_complete`(`false`면 경고) |
| `extension-activation.csv` | 지정한 이름이 활성이 아닐 때, 정의는 있지만 선택되지 않은 것(`NOT_ACTIVE`)인지 정의 자체가 없는 것(`UNKNOWN_EXTENSION`)인지 구분. `ONLY_ACTIVE_EXTENSIONS = false`일 때는 조사대상 목록과 폴더(`relative_dir`, 없으면 `xml_path`의 상위 폴더), 그리고 `resource-files.csv`에 옮겨 적을 extension 속성(`selection_status` 등)으로 쓰며, 이때는 이 파일이 반드시 있어야 함 |

## 실행

1. extension-analyzer를 실행합니다(기본으로 `../extension-analyzer/reports`에 결과가 생깁니다).
2. 이 도구를 실행합니다.

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다. 이클립스에서는 이 폴더를 프로젝트로 가져와(`.project` 포함) `execute.Execute`를 Java Application으로 실행하면 됩니다. JRE System Library는 JavaSE-21이어야 합니다.

```java
static final boolean ONLY_ACTIVE_EXTENSIONS = true;               // true: 활성 extension만, false: 발견된 모든 extension
static final String[] TARGET_EXTENSIONS = {                       // 조사대상 extension 이름
        // "mmmcore", "mmmstorefront",                            //   비워 두면({}) 위 범위의 extension 전체를 조사
};
static final String EXTENSIONS_CSV = "../extension-analyzer/reports"; // extensions.csv, 결과 폴더, 또는 reports 폴더(최신 결과 자동 선택)
static final String HYBRIS_HOME = null;                           // null이면 extension-analyzer summary.csv의 hybris_home
static final String[] EXCLUDED_DIRS = {                           // 들어가지 않을 폴더 이름(대소문자 무시). 전수조사는 {} 그대로
        // "node_modules", ".git", "classes", "testclasses", "eclipsebin",
};
static final boolean INCLUDE_NESTED_EXTENSIONS = false;           // false: 대상 폴더 안의 다른 extension 폴더는 건너뜀
static final boolean ACCELERATOR_RESOURCE_ONLY = false;           // true: Accelerator 화면 리소스가 있는 extension만 출력
static final String OUT_DIR = "reports";                          // 결과 상위 폴더
```

- 상대 경로는 작업 디렉터리 기준입니다. 이클립스의 기본 작업 디렉터리는 프로젝트 폴더이므로, `EXTENSIONS_CSV` 기본값은 형제 프로젝트 extension-analyzer의 기본 출력 위치를 가리킵니다. extension-analyzer도 이클립스에서 기본 설정으로 실행했다면 보통은 `TARGET_EXTENSIONS`만 고치면 됩니다.
- **최신 결과**: `reports` 아래에서 `yyyyMMdd_HHmmss_…` 이름의 결과 폴더 중 이름이 가장 큰 것(가장 최근 실행)을 고릅니다. 그런 이름의 폴더가 없으면 `extensions.csv`의 수정 시각이 가장 최근인 폴더를 고릅니다.
- 실행하면 사용한 설정이 `[info]` 로그로 출력됩니다.

```powershell
.\run.cmd
```

### 2. 명령행 인자로 실행

인자를 하나라도 주면 `EDIT HERE` 설정은 **모두 무시**됩니다.

```powershell
.\run.cmd --exclude-dir node_modules mmmcore mmmstorefront
```

| 인자 | 설명 |
|---|---|
| extension 이름 (위치 인자, 여러 개) | 조사대상. 생략하면 활성 extension 전체 |
| `--extensions-csv <csv\|폴더>` | 생략하면 `../extension-analyzer/reports`(최신 결과) |
| `--base <HYBRIS_HOME>` | `relative_dir`의 기준. 생략하면 `summary.csv`의 `hybris_home` |
| `--exclude-dir <이름>` | 들어가지 않을 폴더 이름. 여러 번 줄 수 있음 |
| `--include-nested` | 대상 폴더 안의 다른 extension 폴더도 일람에 넣음 |
| `--all-extensions` | 활성 여부와 관계없이 발견된 모든 extension을 조사(`ONLY_ACTIVE_EXTENSIONS = false`와 같음) |
| `--accelerator-only` | Accelerator 화면 리소스가 있는 extension만 리포트에 출력(`ACCELERATOR_RESOURCE_ONLY = true`와 같음) |
| `--out <폴더>` | 결과 상위 폴더. 생략하면 `reports` |

메모리 등 JVM 옵션은 `EXTENSION_RESOURCE_ANALYZER_OPTS`로 넘깁니다. 예: `$env:EXTENSION_RESOURCE_ANALYZER_OPTS='-Xmx2g'`

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 모든 대상 extension을 조사했고 읽기 실패가 없음 |
| `1` | 조사하지 못한 대상이 있음(`target-extensions.csv`의 `status`가 `SCANNED`나 `NO_ACCELERATOR_RESOURCE`가 아님), 읽기 실패가 있음(`scan-failures.csv`), 또는 실행 오류. 실행 오류가 아니면 CSV는 저장합니다. |
| `2` | 인자 오류 |

다음 경우에는 CSV를 만들지 않고 오류로 끝납니다.
- extension-analyzer 결과(`extensions.csv`)를 찾지 못함
- `summary.csv`가 `scan_complete=false`임(활성 목록을 믿을 수 없음)
- 활성 extension이 0개임(`ONLY_ACTIVE_EXTENSIONS = true`일 때만)
- `ONLY_ACTIVE_EXTENSIONS = false`인데 `extension-activation.csv`가 없음

## 조사 규칙

- **대상**: `TARGET_EXTENSIONS`에서 활성인 것만 조사합니다. 중복과 빈 이름은 무시합니다. 비워 두면 `extensions.csv`에 있는 활성 extension 전체를 `extensions.csv` 순서대로 조사합니다.
- **모든 extension**(`ONLY_ACTIVE_EXTENSIONS = false`): `extension-activation.csv`에 있는 extension이면 활성 여부와 관계없이 조사합니다. 비워 두면 그 파일의 전체를 그 파일 순서(이름순)대로 조사합니다. 그 파일에 없는 이름은 `UNKNOWN_EXTENSION`입니다. `target-extensions.csv`의 `selection_status`(`NOT_SELECTED` 등)로 활성 여부를 볼 수 있습니다. 활성 extension이 0개여도 오류가 아닙니다.
- **전수**: extension 폴더 아래의 모든 일반 파일을 일람합니다(`extensioninfo.xml`, 숨김 파일, 빌드 산출물 포함). 빼고 싶은 폴더는 `EXCLUDED_DIRS`에 이름으로 지정합니다.
- **안쪽 extension**: 대상 폴더 안에 자기 `extensioninfo.xml`을 가진 하위 폴더가 있으면(예: extension `aaa`의 폴더 `bin/custom/aaa` 안에 다른 extension `bbb`의 폴더 `bin/custom/aaa/bbb`가 있는 경우), 기본값으로는 그 폴더를 건너뛰고 `skipped-paths.csv`에 `NESTED_EXTENSION`으로 남깁니다. 그 extension이 활성이면 그 extension 자체로 조사됩니다. `INCLUDE_NESTED_EXTENSIONS = true`면 바깥 extension의 파일로도 일람합니다(같은 파일이 두 번 나올 수 있음).
- **링크**: 심볼릭 링크와 정션은 따라가지 않고 `skipped-paths.csv`에 `LINK`로 남깁니다.
- **순서**: 폴더마다 파일을 먼저, 그다음 하위 폴더를 내려갑니다. 파일과 하위 폴더는 각각 이름순입니다.
- **파일 확장자**(`file_extension`): 파일 이름의 마지막 `.` 뒤를 소문자로 바꾼 값입니다. `.`이 없거나, 맨 앞에만 있거나(`.gitignore`), 맨 끝에 있으면 빈 값입니다. `a.tar.gz`는 `gz`입니다.

## Accelerator 리소스가 있는 extension만 출력

`ACCELERATOR_RESOURCE_ONLY = true`(인자 `--accelerator-only`)로 실행하면, 기존 Accelerator 화면에 쓰이던 리소스 파일이 **하나라도 있는 extension만** 리포트에 출력합니다. Composable Storefront로 옮길 때 화면 리소스를 가진 extension을 추려 보는 용도입니다.

```powershell
.\run.cmd --accelerator-only
```

### Accelerator 리소스로 보는 파일 확장자

판정에 쓰는 목록은 [`src/com/sapcommerce/resource/AcceleratorFileExtensions.java`](src/com/sapcommerce/resource/AcceleratorFileExtensions.java)의 `TABLE`에 있습니다. 바꿀 때는 그 파일과 아래 표를 함께 고칩니다.

| 파일 확장자 | 내용 |
|---|---|
| `jsp` | JSP 페이지 (화면, CMS 컴포넌트·페이지 템플릿) |
| `jspf` | JSP 페이지에서 include하는 JSP 조각 |
| `tag` | JSP 태그 파일 (`WEB-INF/tags`) |
| `tld` | JSP 태그 라이브러리 정의 |
| `less` | LESS 스타일 소스 (CSS로 컴파일됨) |
| `css` | 스타일 시트 |
| `js` | JavaScript |

판정은 `file_extension` 칼럼과 같은 규칙(파일 이름의 마지막 `.` 뒤, 소문자)으로 합니다. 폴더 위치는 보지 않습니다.

### 동작

- 조사 대상과 탐색 방법은 옵션이 없을 때와 같습니다. 탐색한 뒤에 위 확장자의 파일이 있는지로 extension을 고릅니다.
- **출력되는 extension**: `resource-files.csv`에는 그 extension의 **모든 파일**이 나옵니다(Accelerator 리소스 파일만이 아님). `file-extension-counts.csv`, `file-extension-totals.csv`, `skipped-paths.csv`도 출력되는 extension만 대상입니다.
- **빠지는 extension**: `target-extensions.csv`에만 `status` = `NO_ACCELERATOR_RESOURCE`로 남습니다. 오류가 아니므로 종료 코드에는 영향이 없습니다. 다만 그 extension에서 읽기 실패가 있으면 `scan-failures.csv`에는 남깁니다(읽지 못한 곳에 리소스가 있었을 수 있기 때문).
- `target-extensions.csv`의 `accelerator_file_count`(Accelerator 리소스 파일 수)와 `accelerator_file_extensions`(발견된 확장자, `;` 구분)는 옵션과 관계없이 항상 채워집니다.

### 주의

- `css`와 `js`는 Backoffice, SmartEdit 등 Accelerator가 아닌 extension에도 있습니다. 그런 extension도 출력되므로, `target-extensions.csv`의 `accelerator_file_extensions`가 `css;js`뿐인지, `jsp`나 `less`도 있는지를 함께 보세요.
- `node_modules` 같은 폴더의 `js`도 판정에 들어갑니다. 빼려면 `EXCLUDED_DIRS`(`--exclude-dir`)에 지정하세요.
- `web/addonsrc`, `web/commonwebsrc` 아래의 파일(빌드 때 복사되어 생기는 파일)도 판정에 들어갑니다. 원본인지는 `resource-files.csv`의 `generated_source`로 확인합니다.

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더를 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

| 파일 | 내용 |
|---|---|
| `resource-files.csv` | **파일 일람(본 결과).** `extension`, `extension_relative_dir`(extension 폴더의 HYBRIS_HOME 기준 상대 경로, `/` 구분. 입력 CSV의 `relative_dir`, 없으면 폴더 위치로 계산. HYBRIS_HOME 밖이면 빈 값), `selection_status`, `reason`, `selected_by`, `core_module`, `web_module`, `platform_extension`(extension-analyzer 결과의 같은 이름 칼럼을 그대로 옮김. 입력 CSV에 그 칼럼이 없으면 빈 값), `file_path`(절대 경로), `relative_path`(extension 폴더 기준, `/` 구분), `file_name`, `file_extension`, `top_dir`(extension 바로 아래 폴더 이름. 루트의 파일이면 빈 값), `size_bytes`, `generated_source`(`relative_path`가 `web/addonsrc/` 또는 `web/commonwebsrc/`로 시작하면 `TRUE`, 아니면 `FALSE`. 빌드 때 다른 extension에서 복사되어 생기는 파일), `original_extension`(`generated_source`가 `TRUE`일 때 그 바로 아래 폴더 이름 = 복사 원본 extension 이름. 예: `web/commonwebsrc/acceleratorstorefrontcommons/...` → `acceleratorstorefrontcommons`. `FALSE`이면 빈 값) |
| `target-extensions.csv` | 대상마다 `status`(`SCANNED`, `NOT_ACTIVE`, `UNKNOWN_EXTENSION`, `NOT_ACTIVE_OR_UNKNOWN`, `FOLDER_NOT_FOUND`, `NO_ACCELERATOR_RESOURCE`), 폴더, 파일 수, 바이트 수, 건너뛴 경로 수, 실패 수, `accelerator_file_count`, `accelerator_file_extensions` |
| `file-extension-counts.csv` | extension × 파일 확장자별 파일 수와 바이트 수 |
| `file-extension-totals.csv` | 파일 확장자별 합계(파일 수, 그 확장자가 나온 extension 수, 바이트 수) |
| `skipped-paths.csv` | 일람하지 않은 경로와 이유(`NESTED_EXTENSION`, `EXCLUDED_DIR`, `LINK`, `OTHER`), `generated_source`(그 경로가 extension 폴더 기준 `web/addonsrc/` 또는 `web/commonwebsrc/` 아래면 `TRUE`, 아니면 `FALSE`), `original_extension`(`TRUE`일 때 그 바로 아래 폴더 이름 = 복사 원본 extension. 아니면 빈 값). `resource-files.csv`와 같은 규칙 |
| `scan-failures.csv` | 목록이나 속성을 읽지 못한 경로와 메시지, `generated_source`, `original_extension`(`skipped-paths.csv`와 같음) |
| `summary.csv` | 사용한 `extensions.csv`, `hybris_home`, `target_mode`(`SPECIFIED`/`ALL_ACTIVE`/`ALL_EXTENSIONS`), `only_active_extensions`, 대상 수, 파일 수, `scan_complete`, 설정값, `accelerator_resource_only`, `accelerator_file_extensions`(판정에 쓴 확장자 목록), `no_accelerator_resource_extensions`(빠진 extension 수) 등 |

`NOT_ACTIVE_OR_UNKNOWN`은 `extension-activation.csv`가 없어 둘을 구분할 수 없을 때 씁니다. `NO_ACCELERATOR_RESOURCE`는 `ACCELERATOR_RESOURCE_ONLY = true`일 때 탐색은 했지만 Accelerator 리소스 파일이 없어 리포트에서 뺀 extension입니다.

## 테스트

```powershell
.\test.cmd
```

임시 폴더에 가짜 `HYBRIS_HOME`과 extension-analyzer 결과 폴더 두 개(이전/최신)를 만들어 확인합니다.
- 최신 결과 선택
- 활성 필터(`NOT_ACTIVE`, `UNKNOWN_EXTENSION`, `FOLDER_NOT_FOUND`)
- 모든 extension 모드(비활성도 조사, 활성 0개여도 실행, `extension-activation.csv`가 없으면 오류)
- 전수 일람과 순서, 파일 확장자 규칙
- 제외 폴더, 안쪽 extension
- 집계 CSV와 summary
- `scan_complete=false`일 때 멈추는지
- Accelerator 리소스만 옵션(빠지는 extension의 status, 출력되는 extension의 전체 파일, 집계와 건너뛴 경로에서 빠지는지, 추가 칼럼과 summary)

## 소스 구조

```text
src/execute/
└── Execute.java                 실행 클래스: EDIT HERE 설정, 인자 처리, 콘솔 요약
src/com/sapcommerce/resource/
├── ResourceInventory.java       대상 결정, extension 폴더 전수 탐색, 파일 확장자 규칙
├── AcceleratorFileExtensions.java  Accelerator 화면 리소스로 보는 파일 확장자 목록
├── ActiveExtensions.java        extension-analyzer 결과 읽기(최신 결과 선택, 활성 extension, 비활성/미정의 구분)
├── ReportWriter.java            결과 폴더와 CSV 출력
└── Csv.java                     CSV 읽기/쓰기 (occ-response-analyzer와 같은 코드)
test/com/sapcommerce/resource/
└── ResourceInventoryTest.java   JUnit 없이 실행하는 테스트
```
