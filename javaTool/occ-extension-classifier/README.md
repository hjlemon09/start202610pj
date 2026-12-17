# occ-extension-classifier

SAP Commerce의 **extension마다 OCC(REST 웹 서비스)용인지 판정**해서 CSV로 출력하는 도구입니다. 판정 결과는 OCC용 extension을 구분하고, 그다음 필요한지 아닌지 검토하는 데 씁니다.

- SAP 공식 문서에 나오는 extension은 물론, **공식 문서에 나오지 않는 extension**(어떤 경위로 들어왔는지 모르는 것)도 판정합니다.
- **SAP 폴더를 새로 분석하지 않습니다.** extension의 의존관계와 리소스는 이미 있는 도구의 결과 CSV만 읽습니다.
- 판정 규칙은 [migration/occ_api/occ-resource-identification.md](../../migration/occ_api/occ-resource-identification.md)를 따릅니다.
- Java 21, 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.

## 다른 도구와의 관계

```text
extension-analyzer ──(extension-activation.csv, dependencies.csv)──────────────┐
extension-resource-analyzer --all-extensions ──(resource-files.csv, target-extensions.csv)──┼──▶ occ-extension-classifier
java-ancestor-analyzer ──(java-ancestors.csv)───────────────────────────────────┤
spring-bean-analyzer-from-xml ──(spring-beans.csv, spring-bean-final-references.csv)──┤
java-file-detail-analyzer ──(annotation-usages.csv, imports.csv)─────────────────┤
data-bean-xml-analyzer ──(data-beans.csv)───────────────────────────────────────┘
```

| 입력 | 필수 | 쓰는 것 |
|---|---|---|
| extension-analyzer `extension-activation.csv` | 필수 | 판정 대상 extension 전체(활성이 아닌 것 포함)와 `selection_status`(`EXPLICIT`/`AUTOLOAD`/`PLATFORM`/`DEPENDENCY`/`NOT_SELECTED`/`UNKNOWN`), `reason`, `selected_by`, `relative_dir`, `platform_extension` |
| extension-analyzer `dependencies.csv` | 필수 | `requires-extension` 관계(요구하는 쪽, 요구받는 쪽) |
| extension-analyzer `summary.csv` | 있으면 | `scan_complete=false`이면 경고 |
| extension-resource-analyzer `resource-files.csv` | 필수 | extension 안의 파일 경로(`relative_path`, `file_name`) |
| extension-resource-analyzer `target-extensions.csv`, `summary.csv` | 있으면 | 어느 extension을 조사했는지(`status`), `scan_complete`, Accelerator 옵션 사용 여부, 사용한 extension-analyzer 결과 |
| java-ancestor-analyzer `java-ancestors.csv` | 필수 | `AbstractCustomMapper`를 상속한 클래스 |
| spring-bean-analyzer-from-xml `spring-beans.csv` | 필수 | Bean의 extension, XML, `parent` |
| spring-bean-analyzer-from-xml `spring-bean-final-references.csv` | 필수 | `spring-beans.csv`와 같은 폴더에서 읽음. 컨텍스트별로 `parent`가 실제로 연결되는 정의(alias, 부모 컨텍스트 포함). 이름 없는 Bean(`owner_status`=`ANONYMOUS`)도 나오는 버전이어야 함 |
| java-file-detail-analyzer `annotation-usages.csv` | 필수 | `@WsDTOMapping`이 쓰인 곳. 옆의 `summary.csv`가 `complete=false`이면 경고 |
| java-file-detail-analyzer `imports.csv` | 필수 | `annotation-usages.csv`와 같은 폴더에서 읽음. `...WsDTO` 타입의 import |
| data-bean-xml-analyzer `data-beans.csv` | 필수 | `*-beans.xml`에 정의한 `...WsDTO` 빈. 옆의 `summary.csv`가 `complete=false`이면 경고 |

- `extensions.csv`는 읽지 않습니다. 같은 열이 있지만 활성 extension만 담기 때문입니다. `extension-activation.csv`는 활성이 아닌 extension(`NOT_SELECTED`)과 판단할 수 없는 extension(`UNKNOWN`)도 담습니다.
- `reverse-dependencies.csv`는 읽지 않습니다. 이 extension을 요구하는 쪽(`dependents`, `occ_dependents` 열)은 `dependencies.csv`에서 거꾸로 계산합니다.

각 입력은 CSV 파일, 결과 폴더, 또는 그 도구의 `reports` 폴더(가장 최근 결과 폴더를 자동 선택)로 지정합니다.

## 실행 순서

1. extension-analyzer를 실행합니다.
2. extension-resource-analyzer를 **`--all-extensions`로**(EDIT HERE에서는 `ONLY_ACTIVE_EXTENSIONS = false`) 실행합니다. 활성이 아닌 extension의 파일도 있어야 판정할 수 있기 때문입니다. **`--accelerator-only`는 쓰지 않습니다**(그 옵션으로 빠진 extension은 파일이 없어 `UNDETERMINED`가 됩니다).
3. java-ancestor-analyzer, spring-bean-analyzer-from-xml, java-file-detail-analyzer, data-bean-xml-analyzer를 실행합니다. 하나라도 결과가 없으면 이 도구는 오류로 끝납니다(3-4.의 OCC 전용 요소를 빠짐없이 보기 위해). java-file-detail-analyzer와 data-bean-xml-analyzer는 2.의 `resource-files.csv`를 입력으로 씁니다.
4. 이 도구를 실행합니다.

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다.

```java
static final String EXTENSION_REPORT = "../extension-analyzer/reports";
static final String RESOURCE_REPORT = "../extension-resource-analyzer/reports";
static final String ANCESTOR_REPORT = "../java-ancestor-analyzer/reports";
static final String SPRING_BEAN_REPORT = "../spring-bean-analyzer-from-xml/reports";
static final String ANNOTATION_REPORT = "../java-file-detail-analyzer/reports";
static final String DATA_BEAN_REPORT = "../data-bean-xml-analyzer/reports";
static final String[] OCC_WEB_EXTENSIONS = {       // ycommercewebservices로 만든 프로젝트의 웹 서비스 extension 이름
        // "mycommercewebservices",
};
static final boolean ONLY_ACTIVE_EXTENSIONS = false; // true: 활성 extension만 판정
static final String OUT_DIR = "reports";
```

```powershell
.\run.cmd
```

### 2. 명령행 인자로 실행

인자를 하나라도 주면 `EDIT HERE` 설정은 **모두 무시**됩니다.

```powershell
.\run.cmd --annotation-report ..\java-file-detail-analyzer\reports --occ-web-extension mycommercewebservices
```

| 인자 | 설명 |
|---|---|
| `--extension-report <csv\|폴더>` | 생략하면 `../extension-analyzer/reports` |
| `--resource-report <csv\|폴더>` | 생략하면 `../extension-resource-analyzer/reports` |
| `--ancestor-report <csv\|폴더>` | 생략하면 `../java-ancestor-analyzer/reports` |
| `--spring-bean-report <csv\|폴더>` | 생략하면 `../spring-bean-analyzer-from-xml/reports` |
| `--annotation-report <csv\|폴더>` | 생략하면 `../java-file-detail-analyzer/reports` |
| `--data-bean-report <csv\|폴더>` | 생략하면 `../data-bean-xml-analyzer/reports` |
| `--occ-web-extension <이름>` | OCC AddOn이 설치되는 웹 서비스 extension을 추가. 여러 번 줄 수 있음. `commercewebservices`, `ycommercewebservices`는 항상 포함 |
| `--only-active` | 활성 extension만 판정 |
| `--out <폴더>` | 결과 상위 폴더. 생략하면 `reports` |

JVM 옵션은 `OCC_EXTENSION_CLASSIFIER_OPTS`로 넘깁니다.

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 입력이 완전하고(`scan_complete`가 `false`가 아님) `UNDETERMINED`가 없음 |
| `1` | 입력이 불완전하거나 `UNDETERMINED`가 있음(CSV는 저장함), 또는 실행 오류(입력 CSV를 찾지 못함 등) |
| `2` | 인자 오류 |

## 판정 라벨

extension마다 라벨 하나를 붙입니다. 위에 있는 것이 우선입니다.

| 라벨 | 조건 | 확실도 |
|---|---|---|
| `OCC_OFFICIAL` | 공식 문서에 OCC용으로 나오는 extension(아래 목록) | 확정 |
| `OCC_STRUCTURE` | 공식 문서에 설명은 없지만 OCC 구조 규칙에 맞음: `OCC_EXTENSION_STRUCTURE` 또는 `OCC_ADDON_INSTALLED` | 확정 |
| `OCC_RELATED` | 구조 규칙에는 맞지 않지만 아래 단서가 하나 이상 있음 | 가능성. 사람이 확인 |
| `NOT_OCC` | 파일 목록이 있고, 어떤 단서도 없음 | 이 방법으로는 OCC 근거가 없음 |
| `UNDETERMINED` | 파일 목록이 없고(extension-resource-analyzer가 조사하지 않음), 의존관계 단서도 없음 | 판정 불가 |

### 근거 코드 (`reason_code`)

| 코드 | 라벨 | 조건 |
|---|---|---|
| `OFFICIAL_DOCUMENT` | `OCC_OFFICIAL` | [OfficialOccExtensions.java](src/com/sapcommerce/occ/OfficialOccExtensions.java) 목록에 있음 |
| `OCC_EXTENSION_STRUCTURE` | `OCC_STRUCTURE` | 이름이 `occ`로 끝나고 `resources/occ/v2/<이름>/web/spring/*-web-spring.xml`이 있음 |
| `OCC_ADDON_INSTALLED` | `OCC_STRUCTURE` | `acceleratoraddon/` 아래에 파일이 있고(AddOn), OCC 웹 서비스 extension(`commercewebservices`, `ycommercewebservices`, `--occ-web-extension`)이 `requires-extension`으로 요구함 |
| `NAME_ENDS_WITH_OCC` | `OCC_RELATED` | 이름은 `occ`로 끝나지만 위 Spring 파일이 없음 |
| `OCC_SPRING_FILE` | `OCC_RELATED` | `resources/occ/v2/<폴더>/web/spring/*-web-spring.xml`이 있지만 구조 규칙에 맞지 않음(이름이 `occ`로 끝나지 않거나 폴더 이름이 extension 이름과 다름). 폴더 이름이 `occ`로 끝나면 `commercewebservices`의 import 패턴에 맞아 로드될 수 있다는 것을 `detail`에 적음 |
| `REQUIRES_OCC_MODULE` | `OCC_RELATED` | `commercewebservices` 또는 `commercewebservicescommons`를 요구함 |
| `REQUIRED_ONLY_BY_OCC` | `OCC_RELATED` | 이 extension을 요구하는 쪽이 모두 `OCC_OFFICIAL`/`OCC_STRUCTURE` |
| `CONTAINS_OCC_ADDON_COPY` | `OCC_RELATED` | `web/addonsrc/<AddOn>/`에 `OCC_OFFICIAL`/`OCC_STRUCTURE` AddOn의 복사본이 있음. 이 extension이 OCC 웹 서비스 extension일 수 있으므로, 맞다면 `--occ-web-extension`에 넣고 다시 실행 |
| `WSDTO_MAPPING_ANNOTATION` | `OCC_RELATED` | (annotation-usages.csv) 단순 이름이 `WsDTOMapping`인 어노테이션이 쓰인 곳. 패키지는 조건에 넣지 않으며 `detail`에 해결 결과(`resolution`)를 적음. `path_or_source`는 `파일:줄`. 빌드 복사본(`generated_source`=`TRUE`)은 제외 |
| `ABSTRACT_CUSTOM_MAPPER` | `OCC_RELATED` | (java-ancestors.csv) `extends` 경로에 `AbstractCustomMapper`가 있는 클래스. 빌드 복사본(`generated_source`=`TRUE`)은 제외 |
| `FIELD_MAPPER_BEAN` | `OCC_RELATED` | (spring-bean-final-references.csv) `parent`를 컨텍스트별로 위로 따라가서 `fieldMapper` 또는 `defaultFieldMapper`에 닿는 Bean(간접 상속 포함). `detail`에 컨텍스트, `owner_status`(`WINNER`/`OVERRIDDEN`/`ANONYMOUS` 등), 경로(예: `baseMapping > fieldMapper`)를 적음. 어느 컨텍스트에도 로드되지 않는 Bean(활성이 아닌 extension 등)은 `parent`에 직접 `fieldMapper`라고 쓴 것만 `not loaded ...`로 기록 |
| `WSDTO_CLASS_NAME` | `OCC_RELATED` | 이름이 `...WsDTO.java`인 파일. 이름 규칙일 뿐이므로 단서로만 씀 |
| `WSDTO_IMPORT` | `OCC_RELATED` | (imports.csv) 단순 이름이 `WsDTO`로 끝나는 타입(`WsDTO` 자체는 제외)의 import. extension당 한 행으로 import 수와 예를 적고, `path_or_source`는 첫 import의 `파일:줄`. 이름 규칙일 뿐이므로 단서로만 씀. 빌드 복사본(`generated_source`=`TRUE`)과 `.*` import는 제외 |
| `WSDTO_BEAN_DEFINITION` | `OCC_RELATED` | (data-beans.csv) `*-beans.xml`의 `<bean>` 중 단순 이름이 `WsDTO`로 끝나는 클래스(`WsDTO` 자체, `enum`, `event`는 제외). 빌드가 이 정의로 클래스를 생성하므로 `.java` 파일이 없어도 잡힘. extension당 한 행으로 정의 수와 예를 적고, 다른 extension도 같은 클래스를 정의하면(속성 추가 등) `also defined in ...`으로 적음. `path_or_source`는 첫 정의의 `파일:줄`. 빌드 복사본은 제외 |

라벨이 `OCC_OFFICIAL`/`OCC_STRUCTURE`여도 해당하는 다른 근거 코드는 모두 기록합니다.

`web/addonsrc/<AddOn>/` 아래의 파일(빌드 때 복사된 파일)은 그 extension 자신의 파일로 보지 않습니다. `CONTAINS_OCC_ADDON_COPY` 판정에만 씁니다.

### 공식 문서에 나오는 extension

[`src/com/sapcommerce/occ/OfficialOccExtensions.java`](src/com/sapcommerce/occ/OfficialOccExtensions.java)의 `TABLE`에 있습니다. 추가할 때는 그 extension을 설명하는 SAP Help URL과 함께 넣고, 아래 표도 고칩니다.

| extension | 역할 | deprecated | 출처 |
|---|---|---|---|
| `commercewebservices` | Commerce Facade의 일부를 REST 웹 서비스로 공개 | | [O1] |
| `commercewebservicescommons` | 캐시 제어, 데이터 매핑, 오류 정의, DTO Bean과 매퍼 | | [O3 (deprecated)] |
| `yocc` | OCC extension 템플릿 | | [O1] |
| `cmsocc` | CMS 페이지·컴포넌트 OCC | | [O11] |
| `b2bocc` | B2B OCC | | [O8] |
| `acceleratorocc` | Accelerator 관련 OCC(결제 등) | | [O12] |
| `customerticketingocc` | 고객문의 OCC | | [O14] |
| `ycommercewebservices`, `ycommercewebservicestest` | AddOn 방식 OCC v2의 템플릿과 테스트 | ✓ | [O3 (deprecated)] |
| `yoccaddon` | OCC AddOn 템플릿 | ✓ | [O4 (deprecated)] |
| `acceleratorwebservicesaddon`, `cmsoccaddon`, `b2boccaddon`, `consignmenttrackingoccaddon`, `savedorderformsoccaddon`, `occ-addon-converter` | OCC AddOn과 관련 extension | ✓ | [O2 (deprecated)] |

출처 번호는 [occ-resource-identification.md](../../migration/occ_api/occ-resource-identification.md)의 번호입니다. 그 문서의 2.에 extension마다 근거가 모두 정리되어 있습니다. URL은 결과 CSV의 `official_source`에도 나옵니다.

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더를 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

| 파일 | 내용 |
|---|---|
| `occ-extensions.csv` | **판정 결과(본 결과).** extension당 한 행, `extension-activation.csv` 순서 |
| `occ-evidence.csv` | 근거 하나당 한 행: `extension`, `occ_label`, `reason_code`, `detail`, `path_or_source`(근거가 된 파일 경로, Spring XML, 또는 공식 문서 URL) |
| `summary.csv` | 사용한 입력 CSV, 설정, 라벨별 개수, `inputs_complete`, `complete`, 경고 |

### `occ-extensions.csv`의 열

| 열 | 내용 |
|---|---|
| `extension`, `occ_label`, `reason_codes` | 이름, 라벨, 근거 코드(`;` 구분) |
| `official_role`, `official_deprecated`, `official_source` | 공식 문서 목록에 있을 때 역할, deprecated 여부, URL |
| `selection_status`, `selection_reason`, `selected_by` | extension-analyzer의 활성화 경위(`EXPLICIT`/`AUTOLOAD`/`PLATFORM`/`DEPENDENCY`/`NOT_SELECTED`/`UNKNOWN`와 그 근거) |
| `relative_dir`, `platform_extension` | 위치. 예전 extension-analyzer 결과처럼 `relative_dir`이 없으면 `xml_path`의 폴더 |
| `dependencies` | 이 extension이 요구하는 extension(`;` 구분) |
| `dependents`, `dependent_count` | 이 extension을 요구하는 extension(빼면 영향을 받는 쪽) |
| `occ_dependents` | `dependents` 중 `OCC_OFFICIAL`/`OCC_STRUCTURE`인 것 |
| `resource_report_status` | extension-resource-analyzer에서의 상태(`SCANNED`, `NOT_ACTIVE`, `NOT_IN_RESOURCE_REPORT` 등) |
| `evidence_count` | `occ-evidence.csv`의 행 수 |

## 한계

- 정적 판정입니다. 실제로 API가 노출되는지는 서버에서 확인해야 합니다.
- `@WsDTOMapping`은 이름만으로 판정하므로 다른 패키지의 같은 이름 어노테이션도 근거가 됩니다. `occ-evidence.csv`의 `detail`에서 해결 결과를 확인하세요.
- `fieldMapper` 간접 상속의 컨텍스트 판정은 spring-bean-analyzer-from-xml의 모델(SAP 표준 컨텍스트 구성 가정, XML로 정의한 Bean만)을 따릅니다. 코드로 등록한 Bean은 보지 않습니다.
- `NOT_OCC`는 "이 방법으로는 OCC 근거를 찾지 못했다"는 뜻입니다.
- `ycommercewebservices`로 만든 프로젝트의 웹 서비스 extension은 이름이 자유라서 자동으로 알 수 없습니다. `CONTAINS_OCC_ADDON_COPY`가 나온 extension이 그것인지 확인하고 `--occ-web-extension`에 넣으세요.

## 테스트

```powershell
.\test.cmd
```

임시 폴더에 각 도구의 가짜 결과 CSV를 만들어 확인합니다: 최신 결과 선택, 모든 라벨과 근거 코드, 빌드 복사본 제외, 어노테이션 결과의 `complete=false` 경고, 입력 CSV가 없을 때의 오류, `--occ-web-extension`, `--only-active`, 경고(불완전한 입력, Accelerator 옵션으로 만든 리소스 결과, 다른 extension-analyzer 결과), CSV 출력, CSV 읽기(따옴표, 쉼표, 줄바꿈).

## 소스 구조

```text
src/execute/
└── Execute.java                  실행 클래스: EDIT HERE 설정, 인자 처리, 콘솔 요약
src/com/sapcommerce/occ/
├── OccClassifier.java            입력 읽기, 근거 수집, 라벨 판정
├── OfficialOccExtensions.java    공식 문서에 나오는 OCC extension 목록과 출처 URL
├── ReportLocator.java            입력 CSV 찾기(최신 결과 폴더 선택), summary.csv 읽기
├── ReportWriter.java             결과 폴더와 CSV 출력
└── Csv.java                      CSV 읽기(스트리밍)/쓰기
test/com/sapcommerce/occ/
└── OccClassifierTest.java        JUnit 없이 실행하는 테스트
```
