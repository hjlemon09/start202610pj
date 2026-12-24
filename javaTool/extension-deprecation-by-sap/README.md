# extension-deprecation-by-sap

조사 대상 extension마다 CSV 리포트를 1개씩 만듭니다. 리포트에는 **deprecation 목록**의 행 중 `Deprecated Component Type`이 `EXTENSION`인 행을 모두 쓰고, 각 행의 `Deprecated Component`가 다음 중 어디에 해당하는지 표시합니다.

- 조사 대상 extension 자신이거나 그 `requires-extension` 경로(route)에 나오는지(`in_route`), 나온다면 거기까지의 경로(`route`)
- 현행 환경에서 활성인지, 비활성인지, 찾을 수 없는지(`extension_status`)

`EXTENSION`이 아닌 행(API 엔드포인트)은 조사 대상과 관계가 없으므로 대상별 리포트에 넣지 않고, `agg_other_reason.csv`에 한 번씩만 씁니다.

```text
extension-analyzer ──▶ extension-dependency-tree-analyzer ──(route-ends.csv)──▶ extension-deprecation-by-sap
extension-analyzer ──(extension-activation.csv)───────────────────────────────▶
                                                     input/*.csv (deprecation 목록) ──▶
```

- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.

| 입력 | 쓰는 것 |
|---|---|
| `input/` 폴더의 CSV(1개) | deprecation 목록. 헤더 `Deprecated Component`, `Module`, `Announced deprecation with`, `Planned deletion`, `Reason for deprecation`, `Mitigation plan` |
| extension-dependency-tree-analyzer의 `route-ends.csv` | 시작 extension(`extension` 열)과 경로(`route` 열, 시작부터 맨 끝까지를 ` > `로 이은 것) |
| (위가 없을 때) 같은 결과 폴더의 `dependency-routes.csv` | 시작 extension(`extension` 열)과 경로의 extension(`level1` … `level30` 열) |
| 같은 폴더의 `summary.csv` | 있으면 `inputs_complete=false`, `routes_DEPTH_LIMIT`이 0이 아닐 때 경고. `extension_activation_csv`가 아래 파일과 다르면 경고(다른 결과로 만든 경로) |
| extension-analyzer의 `extension-activation.csv` | extension마다 `selection_status`(`extension_status`와 `investigation_target_extension_status` 열에 씀), `relative_dir`과 `xml_path`(`all_routes.csv`와 `agg_extension_result.csv`의 경로 열에 씀). 없으면 오류. 같은 폴더의 `summary.csv`가 `scan_complete=false`면 경고 |

### 경로(routes) CSV

- `route-ends.csv`를 먼저 읽습니다. 결과 폴더에 `route-ends.csv`가 없으면(`route-ends.csv`를 출력하기 전 버전의 결과) 같은 폴더의 `dependency-routes.csv`를 읽고 `summary.csv`에 경고를 남깁니다. 어느 쪽을 읽어도 리포트 내용은 같습니다.
- reports 폴더를 주면 둘 중 하나라도 있는 결과 폴더 중 최신 것을 씁니다.
- 파일을 직접 지정하면 헤더로 형식을 판별합니다(`route` 열이 있으면 `route-ends.csv`, `level1` 열이 있으면 `dependency-routes.csv`).

### deprecation 목록(input) CSV

- 프로젝트 바로 아래 `input/` 폴더에 CSV를 **1개만** 둡니다. 0개이거나 2개 이상이면 오류입니다(파일을 직접 지정할 수도 있음).
- 문자 코드는 UTF-8(BOM 있음/없음)과 Windows 일본어(MS932)를 자동 판별합니다. Excel에서 저장한 CSV도 그대로 읽습니다.
- 열은 **헤더 이름**으로 찾습니다(앞뒤 공백, 대소문자 무시). 열 순서는 상관없고, 다른 열이 더 있어도 무시합니다. 6개 헤더 중 하나라도 없으면 오류입니다.
- 모든 값이 빈 행은 건너뜁니다.

## 조사 방법

1. 조사 대상 extension을 정합니다. `TARGET_EXTENSIONS`(또는 명령행의 이름)에 지정한 extension, 지정이 없으면 경로 CSV의 시작 extension 전체(나온 순서).
2. 대상 extension마다, 경로 CSV에서 그 extension이 시작인 모든 행의 경로(`route-ends.csv`는 `route` 열, `dependency-routes.csv`는 `level1` … `level30`)에 나오는 extension을 모읍니다. 대상 extension 자신도 포함합니다.
   - extension-dependency-tree-analyzer가 이름 뒤에 붙인 표시(` (custom)`, ` (standard, deprecated)` 등)는 떼고 비교합니다.
   - 찾지 못한 의존(`NOT_FOUND`)의 이름도 경로에 있으므로 비교 대상입니다.
3. deprecation 목록의 `EXTENSION` 행 각각에 대해 `Deprecated Component`가 2.의 extension 이름 중 하나와 **일치**하면 `in_route`를 `TRUE`, 아니면 `FALSE`로 씁니다. 일치하지 않는 행도 리포트에 씁니다.
   - 일치는 앞뒤 공백을 떼고 **대소문자를 무시한 완전 일치**입니다. 부분 일치(예: `commerceservices`와 `commerceservices extension`)는 일치로 보지 않습니다.
   - 단, `Deprecated Component` 끝의 ` (legacy)`는 떼고 비교합니다(예: `promotions (legacy)`는 extension `promotions`와 일치). SAP 공식 목록이 일부 extension 이름에 붙이는 표시이기 때문입니다. 리포트에는 목록의 값 그대로 씁니다.
   - 같은 행은 경로의 여러 extension과 일치해도 한 번만 씁니다. 행 순서는 input 파일의 순서입니다.
4. 일치한 행(`in_route`=`TRUE`)의 `route` 열에, 대상 extension에서 그 `Deprecated Component`까지의 경로를 씁니다.
   - 형식은 `shop > shopfacades > commerceservices`처럼 extension 이름을 ` > `로 잇습니다(표시 ` (custom)` 등은 뗌). 대상 extension 자신이 일치하면 `shop`처럼 자신만 씁니다.
   - 같은 extension에 이르는 경로가 여러 개면 **가장 짧은 경로** 하나를 씁니다. 길이가 같으면 경로 CSV에서 먼저 나온 경로입니다.

지정한 이름이 경로 CSV의 시작 extension에 없으면, 그 이름 자신만 비교해서 리포트를 만들고 `targets.csv`에 `NOT_IN_REPORT`로 표시합니다(종료 코드 1).

## 실행

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다.

```java
static final String INPUT = "input";                 // deprecation 목록 CSV, 또는 그 CSV가 하나만 있는 폴더
static final String DEPENDENCY_TREE_REPORT = "../extension-dependency-tree-analyzer/reports";
                                                     // route-ends.csv, 결과 폴더, 또는 reports 폴더(최신 결과 자동 선택)
static final String EXTENSION_REPORT = "../extension-analyzer/reports";   // extension-activation.csv(extension_status)
static final String[] TARGET_EXTENSIONS = {          // 조사 대상 extension. 비워 두면({}) report의 extension 전체
        "mmmcore", "mmmocc",
};
static final String OUT_DIR = "reports";
```

```powershell
.\run.cmd
```

### 2. 명령행 인자로 실행

인자를 하나라도 주면 `EDIT HERE` 설정은 **모두 무시**됩니다.

```powershell
.\run.cmd mmmcore mmmocc
```

| 인자 | 설명 |
|---|---|
| `--input <csv\|폴더>` | 생략하면 `input` |
| `--dependency-tree-report <csv\|폴더>` | 생략하면 `../extension-dependency-tree-analyzer/reports` |
| `--extension-report <csv\|폴더>` | extension-analyzer의 `extension-activation.csv`. 생략하면 `../extension-analyzer/reports` |
| `--out <폴더>` | 생략하면 `reports` |
| `extension-name ...` | 조사 대상 extension 이름. 생략하면 report의 extension 전체 |

JVM 옵션은 `EXTENSION_DEPRECATION_BY_SAP_OPTS`로 넘깁니다.

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 정상 |
| `1` | 지정한 이름이 경로 CSV에 없음, 또는 실행 오류(input CSV가 없거나 여러 개, `extension-activation.csv`가 없음, 헤더 부족 등) |
| `2` | 인자 오류 |

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더에 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

### `<조사 대상 extension>.csv` (대상마다 1개)

| 열 | 내용 |
|---|---|
| `Investigation target extension` | 항상 조사 대상 extension 자신 |
| `in_route` | `Deprecated Component`가 대상 extension 자신이거나 그 경로에 나오면 `TRUE`, 아니면 `FALSE`(위 「조사 방법」 3.) |
| `route` | 대상 extension에서 `Deprecated Component`까지의 가장 짧은 경로(위 「조사 방법」 4.). `in_route`가 `FALSE`면 빈 값 |
| `depth` | 그 경로의 단계 수. 대상 extension 자신이 일치하면 `0`, 직접 의존이면 `1`. `in_route`가 `FALSE`면 빈 값 |
| `Deprecated Component Type` | 항상 `EXTENSION`(아래 「`Deprecated Component Type`의 값」) |
| `extension_status` | 현행 환경에서의 `Deprecated Component`(deprecated되는 extension)의 상태(아래 「`extension_status`의 값」) |
| `Deprecated Component` … `Mitigation plan` | input 행의 같은 이름 열의 값 그대로 |
| `Reason for deprecation (ja)`, `Mitigation plan (ja)` | 각각 바로 왼쪽 열(`Reason for deprecation`, `Mitigation plan`)의 일본어 번역(아래 「일본어 번역」) |

deprecation 목록의 행 중 `EXTENSION`인 행만 모두, input 파일의 순서로 나옵니다. 영향이 있는 것만 보려면 `in_route`를 `TRUE`로 필터링합니다. 파일 이름에 쓸 수 없는 문자는 `_`로 바꿉니다. 대상 이름이 `targets`, `summary`, `agg_extension_result`, `agg_other_reason`, `all_routes`이면 앞에 `_`를 붙입니다.

#### `Deprecated Component Type`의 값

SAP 공식 문서 [Deprecation Status](https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/8bb15ed586691014a948d1553f4947cf.html?version=v2211)(2211)의 `Deprecated Component`는 두 종류입니다.

| 값 | 조건 | 예 |
|---|---|---|
| `API_ENDPOINT` | HTTP 메서드(`GET`, `POST`, `PUT`, `PATCH`, `DELETE`, `HEAD`, `OPTIONS`) 뒤에 공백과 `/`로 시작하는 경로가 옴(대소문자 무시) | `GET /{baseSiteId}/vouchers/{code}` |
| `EXTENSION` | 그 밖의 모든 값(extension, AddOn) | `addonsupport`, `promotions (legacy)` |

`EXTENSION` 행은 대상별 파일과 `agg_extension_result.csv`에, `API_ENDPOINT` 행은 `agg_other_reason.csv`에만 나옵니다.

#### `extension_status`의 값

extension-analyzer의 `extension-activation.csv`에서 같은 이름(대소문자 무시, 끝의 ` (legacy)`는 뗌)의 `selection_status`로 정합니다. 설정 파일을 정적으로 해석한 결과이며, 실행 중인 서버를 확인한 것은 아닙니다.

| 값 | 의미 | `selection_status` |
|---|---|---|
| `ACTIVE (EXPLICIT)` | 활성. `localextensions.xml`에서 직접 지정됨 | `EXPLICIT` |
| `ACTIVE (AUTOLOAD)` | 활성. `<path autoload="true">`로 포함됨 | `AUTOLOAD` |
| `ACTIVE (PLATFORM)` | 활성. `bin/platform/ext`의 기본 자동 로드 | `PLATFORM` |
| `ACTIVE (DEPENDENCY)` | 활성. 선택된 extension의 `requires-extension`으로 포함됨 | `DEPENDENCY` |
| `INACTIVE` | 비활성(extension은 있지만 선택되지 않음) | `NOT_SELECTED` |
| `NOT_FOUND` | extension 자체를 찾을 수 없음 | (행이 없음) |
| `UNKNOWN` | extension은 있지만 활성인지 판단할 수 없음 | `UNKNOWN` |
| (빈 값) | `Deprecated Component`가 빈 행 | - |

#### 일본어 번역

- 번역은 `src/com/sapcommerce/deprecation/JapaneseTranslations.java`의 `EDIT HERE`에 문구별 블록으로 있습니다(2026-12-22의 Deprecation Status 기준). SAP 공식 번역이 아니라 내용을 전하기 위한 번역입니다.
- 영어 문구에 블록의 키워드가 모두 있고 길이(공백 제외)가 거의 같으면(±5%, 최소 ±5자) 그 블록의 번역을 씁니다. 공백, 줄바꿈, 대소문자 차이는 무시합니다. 날짜만 바뀌는 등 길이와 키워드가 그대로인 변경은 알아채지 못합니다.
- `Please use <메서드> <경로> instead.` 형식은 어떤 엔드포인트든 번역합니다.
- 영어 열이 비어 있으면 번역 열도 빈 값입니다. 맞는 블록이 없으면 `(未翻訳)`로 쓰고, `summary.csv`에 해당 component와 문구의 길이를 경고로 남깁니다.
- 새 문구가 생기면 블록(id, 경고에 나온 길이, 키워드, 번역)을 추가하고, 팀 공유 문서 `teamShare/deprecation_status_ja.md`에도 같은 번역을 넣습니다. 둘이 다르면 테스트가 실패합니다.

### `agg_extension_result.csv` (모든 대상의 취합)

모든 조사 대상의 `<조사 대상 extension>.csv`의 행을 한 파일에 모은 것입니다. 열은 대상별 파일의 열에, `Investigation target extension` 바로 뒤의 3개 열(조사 대상 자신의 정보)을 더한 것입니다. 행 순서는 대상의 순서(`targets.csv`와 같음), 대상 안에서는 input 파일의 순서입니다. 행 수는 대상 수 × deprecation 목록의 `EXTENSION` 행 수입니다.

| 추가된 열 | 내용 |
|---|---|
| `investigation_target_relative_path`, `investigation_target_absolute_path` | 조사 대상 extension의 폴더(`HYBRIS_HOME` 기준)와 절대 경로 폴더. `extension-activation.csv`에 없으면 빈 값 |
| `investigation_target_extension_status` | **조사 대상** extension의 상태. 값은 위 「`extension_status`의 값」과 같음 |

`extension_status`는 조사 대상이 아니라 **`Deprecated Component`(deprecated되는 extension)** 의 상태입니다.

### `agg_other_reason.csv` (`EXTENSION`이 아닌 행)

deprecation 목록의 행 중 `EXTENSION`이 아닌 행(`API_ENDPOINT`)을 input 파일의 순서로 **한 번씩만** 씁니다. 조사 대상 수와 관계없습니다. 해당 행이 없으면 헤더만 있습니다.

열은 `Deprecated Component Type`, `Deprecated Component` … `Mitigation plan (ja)`입니다. 조사 대상이나 extension에 관한 열(`Investigation target extension`, `in_route`, `route`, `depth`, `extension_status`)은 없습니다. 그 API를 실제로 쓰는지는 이 도구로 알 수 없습니다.

### `all_routes.csv` (모든 경로)

경로 CSV의 **모든 경로**(시작 extension부터 맨 끝까지)를 경로 하나당 한 행씩, 같은 순서로 쓰고, 그 경로에 deprecation 목록의 extension이 있는지와 몇 번째 단계에 나오는지를 표시합니다. 영향을 받는 extension을 빠짐없이 잡았는지 확인할 때 씁니다.

| 열 | 내용 |
|---|---|
| `route_start` | 경로의 시작점 extension |
| `route_start_relative_path`, `route_start_absolute_path` | 시작점의 폴더(`HYBRIS_HOME` 기준)와 절대 경로 폴더 |
| `route_start_selection_status` | 시작점의 선택 상태. `extension-activation.csv`의 `selection_status` 값 그대로. 그 파일에 없으면 `NOT_FOUND` |
| `route_end` | 경로의 맨 끝 extension. 의존이 없는 extension은 자기 자신 |
| `route_end_relative_path`, `route_end_absolute_path` | 끝점의 폴더와 절대 경로 폴더. extension을 찾을 수 없으면 빈 값 |
| `route` | 시작점부터 끝점까지를 ` > `로 이은 것(표시 ` (custom)` 등은 뗌) |
| `is_active_route` | 활성 경로인지. 시작점의 `selection_status`가 `NOT_SELECTED`이면 `FALSE`, 그 밖에는 `TRUE` |
| `is_deprecated_in_route` | 시작점이 deprecation 목록의 `EXTENSION` 행의 extension에 의존해서 영향을 받으면 `TRUE`. 경로에 그런 extension이 없거나, **시작점 자신이 deprecated이면 항상 `FALSE`** |
| `deprecated_extensions` | 그 경로에 있는 deprecated extension. 여러 개면 경로에 나온 순서대로 `;`로 이음. 없으면 빈 값 |
| `deprecated_depths` | `deprecated_extensions`가 나오는 단계. 시작점 자신은 `0`, 직접 의존은 `1`. 여러 개면 같은 순서로 `;`로 이음. 없으면 빈 값 |
| `route_brokable_connections` | 경로에서 가장 먼저 나오는 deprecated extension **뒤에** 나오는 extension 중 deprecated가 아닌 것 모두(경로 순서대로 `;`로 이음). 그 deprecated extension이 없어지면 이 경로로는 `route_start`와 연결이 끊어지는 것들. `is_deprecated_in_route`가 `FALSE`이거나 뒤에 해당하는 것이 없으면 빈 값 |

예:

| `route` | `is_deprecated_in_route` | `deprecated_extensions` | `deprecated_depths` | `route_brokable_connections` |
|---|---|---|---|---|
| `s > d1 > x > d2` | `TRUE` | `d1;d2` | `1;3` | `x` |
| `free > x` | `FALSE` | (빈 값) | (빈 값) | (빈 값) |
| `d1 > y` | `FALSE` | `d1` | `0` | (빈 값) |
| `d1 > x > d2` | `FALSE` | `d1;d2` | `0;2` | (빈 값) |

- `TARGET_EXTENSIONS`와 관계없이, 경로 CSV의 **시작 extension 전체**가 대상입니다. extension-dependency-tree-analyzer를 조건(이름, 폴더, 활성만)으로 좁혀 실행했다면 그 조건 밖의 extension에서 시작하는 경로는 없습니다.
- `is_active_route`는 시작점만 보고 정합니다. 시작점의 상태가 `UNKNOWN`이거나 `NOT_FOUND`이면 활성인지 알 수 없지만, 빠뜨리지 않도록 `TRUE`로 쓰고 `summary.csv`에 그 extension을 경고로 남깁니다.
- 시작점 자신이 deprecated이면(`deprecated_extensions`에 `route_start`가 있고 depth `0`이 있음) 다른 deprecated extension에도 의존하더라도 `is_deprecated_in_route`는 `FALSE`입니다. 이때도 `deprecated_extensions`와 `deprecated_depths`에는 경로의 deprecated extension을 모두 씁니다.
- 순환으로 같은 extension이 다시 나오는 경로에서는 처음 나온 단계만 씁니다. `route_brokable_connections`에도 앞에서 이미 나온 extension은 다시 쓰지 않습니다.
- `route_brokable_connections`는 **그 행의 경로만** 보고 씁니다. 같은 `route_start`에서 deprecated extension을 거치지 않는 다른 경로로도 닿는 extension은 실제로는 연결이 끊어지지 않습니다. deprecation 목록에 있는 extension은 뒤에 나와도 쓰지 않습니다.
- 대상을 지정하지 않고 실행하면, `is_deprecated_in_route`가 `TRUE`인 행의 `route_start`와 `deprecated_extensions`의 조합은 `agg_extension_result.csv`의 `in_route`=`TRUE`인 조합에서 자신이 deprecated인 대상을 뺀 것과 같습니다(`agg_extension_result.csv`의 `in_route`는 대상 자신이 deprecated여도 `TRUE`).
- 행 수가 Excel의 상한(1,048,576행)을 넘으면 `summary.csv`에 경고합니다.

### `targets.csv`, `summary.csv`

| 파일 | 내용 |
|---|---|
| `targets.csv` | 대상마다 `status`(`FOUND`/`NOT_IN_REPORT`), 경로의 extension 수(자신 제외), 일치 행 수(`in_route`=`TRUE`), 일치한 `Deprecated Component`(`;` 구분), 리포트 파일 이름 |
| `summary.csv` | 사용한 input(문자 코드, 행 수, 그중 `EXTENSION` 행 수 `input_extension_rows`와 그 밖의 행 수 `input_other_rows`), 읽은 경로 CSV(`routes_csv`), `extension_activation_csv`, 대상 조건, 대상 수, 일치가 있는 대상 수, 전체 일치 행 수, `all_routes.csv`의 행 수(`all_routes`)와 그중 `is_deprecated_in_route`가 `TRUE`인 행 수(`all_routes_with_deprecated`), 각각의 활성 경로 수(`all_routes_active`, `all_routes_with_deprecated_active`), 그 시작 extension 수와 deprecated extension 수, `complete`, 경고 |

## 테스트

```powershell
.\test.cmd
```

## 한계

- `Deprecated Component`는 extension 이름과의 완전 일치(끝의 ` (legacy)`는 제외)만 봅니다. 클래스명, 기능명, 여러 이름을 한 칸에 적은 행은 일치하지 않습니다. API 엔드포인트(`API_ENDPOINT`) 행은 비교하지 않습니다.
- extension-dependency-tree-analyzer가 `level30`보다 깊이 따라가지 않은 extension(`DEPTH_LIMIT`)은 비교되지 않습니다(`summary.csv`에 경고).
- `requires-extension`에 의한 의존만 봅니다. `requires-extension`에 적지 않고 deprecated extension의 클래스, Spring bean, 타입 등을 쓰는 경우나 AddOn 설치 관계는 나오지 않습니다.
