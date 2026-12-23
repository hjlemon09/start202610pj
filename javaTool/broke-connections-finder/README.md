# broke-connections-finder

deprecated extension을 제거하면 시작 extension(`route_start`)과의 연결이 끊어지는 extension을 찾고, deprecated extension을 거치지 않는 **대체 루트**가 있는지 표시합니다.

```text
extension-deprecation-by-sap ──(all_routes.csv)──▶ broke-connections-finder ──▶ broke-connections.csv
```

- `all_routes.csv`만 읽습니다. SAP 폴더를 새로 분석하지 않습니다.
- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.

## 찾는 방법

1. `all_routes.csv`에서 `is_deprecated_in_route`가 `TRUE`인 루트를 고릅니다.
2. 그 루트의 `route_brokable_connections`(가장 먼저 나오는 deprecated extension 뒤에 나오는, deprecated가 아닌 extension)를 하나씩 나누어 `breakable-connections`에 적습니다. **루트 하나 × extension 하나가 한 행**입니다. 뒤에 아무것도 없는 루트는 끊어지는 연결이 없으므로 행이 없습니다.
3. `route_start`가 같은 루트 중, deprecated extension을 거치지 않고 그 extension에 닿는 것을 모두 찾습니다. 이것이 대체 루트입니다.
   - `is_deprecated_in_route`가 `FALSE`인 루트: 그 extension을 포함하면 대체 루트입니다.
   - `is_deprecated_in_route`가 `TRUE`인 루트: 그 extension이 가장 먼저 나오는 deprecated extension보다 **앞에** 있으면 대체 루트입니다. 예를 들어 `s > a > z > d2`는 `d2`를 제거해도 `s > a > z`가 남으므로 `z`의 대체 루트입니다. 뒤에 있으면 그 루트도 끊어지므로 대체 루트가 아닙니다.
4. 이름은 대소문자를 무시한 완전 일치로 비교합니다.

## 실행

`src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다. 기본값 그대로면 extension-deprecation-by-sap의 최신 결과를 읽습니다.

```powershell
.\run.cmd
```

인자를 하나라도 주면 `EDIT HERE` 설정은 **모두 무시**됩니다.

| 인자 | 설명 |
|---|---|
| `--all-routes <csv\|폴더>` | `all_routes.csv`, 결과 폴더, 또는 reports 폴더. 생략하면 `../extension-deprecation-by-sap/reports` |
| `--max-cell-chars <수>` | `alternative-routes` 한 칸의 최대 글자 수. 생략하면 `32767`(Excel의 한 칸 상한). `0`이면 제한 없음 |
| `--out <폴더>` | 생략하면 `reports` |

JVM 옵션은 `BROKE_CONNECTIONS_FINDER_OPTS`로 넘깁니다(예: 메모리가 부족하면 `-Xmx8g`).

종료 코드: `0` 정상, `1` 실행 오류(입력이 없음, 열이 없는 이전 버전의 결과 등), `2` 인자 오류.

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더에 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

### `broke-connections.csv`

`route` + `breakable-connections`의 조합이 행을 구분하는 유니크 키입니다.

| 열 | 내용 |
|---|---|
| `route_start`, `route_start_relative_path`, `is_active_route`, `route`, `deprecated_extensions` | `all_routes.csv`의 값 그대로 |
| `breakable-connections` | 이 루트에서 deprecated extension을 제거하면 `route_start`와의 연결이 끊어지는 extension(한 행에 하나) |
| `has-alternative-route` | 대체 루트가 있으면 `TRUE`, 없으면 `FALSE` |
| `alternative-route-count` | 대체 루트의 수 |
| `alternative-routes` | 대체 루트(시작점부터 맨 끝까지의 루트 전체). deprecated extension의 이름 뒤에는 ` (deprecated)`를 붙임. 여러 개면 짧은 것부터 `;`로 이음. 없으면 빈 값 |

예(`d1`, `d2`가 deprecated):

| `route` | `breakable-connections` | `has-alternative-route` | `alternative-routes` |
|---|---|---|---|
| `s > d1 > x > y` | `x` | `TRUE` | `s > a > x;s > b > c > x` |
| `s > d1 > x > y` | `y` | `FALSE` | (빈 값) |
| `s > d1 > z` | `z` | `TRUE` | `s > a > z > d2 (deprecated)` |

`has-alternative-route`가 `FALSE`인 extension이, 시작 extension의 `extensioninfo.xml`에 따로 적어야 할 후보입니다. 시작 extension이 실제로 쓰는지는 이 도구로 알 수 없습니다.

- 대체 루트가 많아 한 칸의 최대 글자 수를 넘으면 짧은 루트부터 들어가는 만큼만 쓰고 `summary.csv`에 경고합니다. `alternative-route-count`는 항상 전체 수입니다.

### `summary.csv`

읽은 파일, 루트 수, 행 수, 대체 루트가 있는 행과 없는 행의 수, 중복을 뺀 `route_start` + `breakable-connections` 조합의 수(`start_and_connection…`), 경고.

## 한계

- `all_routes.csv`에 있는 루트만 봅니다. 앞 단계의 경고(`summary.csv`)가 있으면 대체 루트가 빠질 수 있습니다.
- `requires-extension`에 의한 연결만 봅니다.

## 테스트

```powershell
.\test.cmd
```
