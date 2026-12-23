# accelerator-extension-classifier

Accelerator UI(JSP Storefront와 그 AddOn)가 deprecated되고 headless(Composable Storefront + OCC)로 바뀔 때 **영향을 받을 수 있는 extension**을, SAP 공식 문서를 보지 않고 extension의 파일만으로 찾아 CSV로 출력합니다.

- extension-resource-analyzer의 결과(`resource-files.csv`)를 바탕으로 판정합니다. 파일 목록 외에 `*Controller.java`, `extensioninfo.xml`, `*.impex`는 `resource-files.csv`의 `file_path`로 **내용을 읽습니다**(SAP 폴더는 읽기만 함).
- occ-extension-classifier의 결과(`occ-extensions.csv`)가 있으면 OCC extension을 알아내는 데 씁니다. 없으면 내장 규칙을 씁니다.
- Java 21 표준 라이브러리만 씁니다. 실행 클래스는 이 저장소의 규칙대로 `execute.Execute`입니다.

## 다른 도구와의 관계

```text
extension-analyzer ──▶ extension-resource-analyzer ──(resource-files.csv, target-extensions.csv)──┐
                                    occ-extension-classifier ──(occ-extensions.csv, 선택)────────┴──▶ accelerator-extension-classifier
```

| 입력 | 필수 | 쓰는 것 |
|---|---|---|
| extension-resource-analyzer `resource-files.csv` | 필수 | `extension`, `relative_path`, `file_name`, `file_extension`, `file_path`, `generated_source`, `original_extension`. `extension_relative_dir`, `selection_status`, `platform_extension`, `web_module`은 결과에 옮겨 적음 |
| 같은 폴더의 `target-extensions.csv` | 있으면 | 판정 대상 extension과 `status`(조사하지 않은 extension은 `UNDETERMINED`) |
| 같은 폴더의 `summary.csv` | 있으면 | `scan_complete=false`이면 경고, `accelerator_resource_only=true`이면 경고 |
| occ-extension-classifier `occ-extensions.csv` | 선택 | `occ_label`이 `OCC_OFFICIAL`/`OCC_STRUCTURE`인 extension을 OCC extension으로 봄 |

각 입력은 CSV 파일, 결과 폴더, 또는 그 도구의 `reports` 폴더(가장 최근 결과 폴더를 자동 선택)로 지정합니다.

## 실행 순서

1. extension-analyzer를 실행합니다.
2. extension-resource-analyzer를 **`--accelerator-only` 없이** 실행합니다. 그 옵션으로 빠진 extension은 파일 목록이 없어 Controller나 AddOn 구조를 볼 수 없으므로 `UNDETERMINED`가 됩니다. 활성이 아닌 extension까지 보려면 `--all-extensions`로 실행합니다.
3. (선택) occ-extension-classifier를 실행합니다.
4. 이 도구를 실행합니다.

### 1. 소스 안의 설정값으로 실행 (인자 없음, 이클립스 기본)

`src/execute/Execute.java` 앞부분의 `EDIT HERE` 블록을 고친 다음 인자 없이 실행합니다.

```java
static final String RESOURCE_REPORT = "../extension-resource-analyzer/reports";
static final String OCC_REPORT = "../occ-extension-classifier/reports";   // null이면 쓰지 않음(내장 규칙)
static final String[] TARGET_EXTENSIONS = {                              // 비워 두면({}) 리소스 결과의 extension 전체
        "mmmstorefront", "mmmcore",
};
static final String OUT_DIR = "reports";
```

```powershell
.\run.cmd
```

### 2. 명령행 인자로 실행

인자를 하나라도 주면 `EDIT HERE` 설정은 **모두 무시**됩니다.

```powershell
.\run.cmd --occ-report ..\occ-extension-classifier\reports mmmstorefront mmmcore
```

| 인자 | 설명 |
|---|---|
| `--resource-report <csv\|폴더>` | 생략하면 `../extension-resource-analyzer/reports` |
| `--occ-report <csv\|폴더>` | 생략하면 `../occ-extension-classifier/reports`. 찾지 못하면 경고하고 내장 규칙을 씀 |
| `--no-occ-report` | `occ-extensions.csv`를 쓰지 않음(내장 규칙) |
| `--out <폴더>` | 생략하면 `reports` |
| `extension-name ...` | 판정할 extension. 생략하면 리소스 결과의 extension 전체 |

JVM 옵션은 `ACCELERATOR_EXTENSION_CLASSIFIER_OPTS`로 넘깁니다.

### 종료 코드

| 코드 | 의미 |
|---|---|
| `0` | 입력이 완전하고, 읽지 못한 파일이 없고, `UNDETERMINED`가 없음 |
| `1` | 입력이 불완전, 읽지 못한 파일이 있음, `UNDETERMINED`가 있음(CSV는 저장함), 또는 실행 오류 |
| `2` | 인자 오류 |

## 판정 라벨

extension마다 라벨 하나를 붙입니다. 위에 있는 것이 우선입니다.

| 라벨 | 조건 | 뜻 |
|---|---|---|
| `ACCELERATOR_UI` | Accelerator 전용 근거(`ACCELERATOR_SPECIFIC`)가 하나 이상 | Accelerator UI 자체이거나 그 일부. deprecated의 직접 영향 범위 |
| `FRONTEND_CANDIDATE` | Accelerator 전용 근거는 없고 프런트엔드 근거(`FRONTEND`)가 있음 | 화면 리소스나 MVC Controller는 있지만 Accelerator와의 연결은 보이지 않음. hac 같은 관리 화면일 수 있으므로 사람이 확인 |
| `ACCELERATOR_UI_DEPENDENT` | 위 둘이 없고, `ACCELERATOR_UI` extension을 `requires-extension`으로 요구함 | 간접 영향. Accelerator UI를 빼면 의존을 끊어야 함 |
| `NOT_ACCELERATOR_UI` | 파일 목록이 있고 어떤 근거도 없음 | 이 방법으로는 영향 근거가 없음 |
| /** `UNDETERMINED` | 파일 목록이 없음(extension-resource-analyzer가 조사하지 않음, `NO_ACCELERATOR_RESOURCE` 포함) | 판정 불가 **/ |

### 근거 코드 (`reason_code`)

`relative_path`는 extension 폴더 기준입니다. 빌드 복사본(`web/addonsrc/…`, `web/commonwebsrc/…`, `generated_source`=`TRUE`)은 그 extension 자신의 파일로 세지 않고, `STOREFRONT_ADDON_TARGET`과 `INSTALLED_AS_ADDON`에만 씁니다. `testsrc` 아래의 Controller와 impex는 보지 않습니다.

| 코드 | 종류 | 조건 |
|---|---|---|
| `ACCELERATOR_ADDON_STRUCTURE` | `ACCELERATOR_SPECIFIC` | `acceleratoraddon/web/` 아래에 파일이 있음(JSP Storefront에 설치하는 AddOn의 구조) |
| `STOREFRONT_ADDON_TARGET` | `ACCELERATOR_SPECIFIC` | `web/addonsrc/<AddOn>/` 또는 `web/commonwebsrc/<extension>/`에 빌드 복사본이 있음. AddOn이 설치된 JSP Storefront |
| `INSTALLED_AS_ADDON` | `ACCELERATOR_SPECIFIC` | 다른 extension의 `web/addonsrc/` 또는 `web/commonwebsrc/`에 이 extension의 복사본이 있음(복사 원본 = `original_extension`) |
| `ACCELERATOR_UI_FOLDER` | `ACCELERATOR_SPECIFIC` | `web/webroot/_ui/` 또는 `acceleratoraddon/web/webroot/_ui/` 아래에 파일이 있음(Accelerator UI 자산 폴더) |
| `ACCELERATOR_MVC_CONTROLLER` | `ACCELERATOR_SPECIFIC` | REST가 아닌 Controller 중 Accelerator와 연결된 것(아래 「Controller 판정」)이 있음. OCC extension은 제외 |
| `REQUIRES_ACCELERATOR_UI_BASE` | `ACCELERATOR_SPECIFIC` | `extensioninfo.xml`에서 `acceleratorstorefrontcommons` 또는 `addonsupport`를 요구함(주석 안은 무시) |
| `CMS_JSP_TEMPLATE_IMPEX` | `ACCELERATOR_SPECIFIC` | `*.impex`에 `frontendTemplateName` 또는 `JspIncludeComponent`가 있음(JSP 템플릿용 CMS 데이터) |
| `JSP_VIEW_RESOURCE` | `FRONTEND` | `jsp`, `jspf`, `tag`, `tld` 파일이 있음 |
| `LESS_RESOURCE` | `FRONTEND` | `less` 파일이 있음 |
| `STATIC_WEB_RESOURCE` | `FRONTEND` | `css`, `js` 파일이 있음. `backoffice/` 아래, 경로에 `smartedit`나 `node_modules/`가 있는 것은 세지 않음(개수는 `detail`에 적음) |
| `MVC_CONTROLLER` | `FRONTEND` | REST가 아니고 Accelerator와의 연결도 없는 Controller가 있음. OCC extension은 제외 |
| `DEPENDS_ON_ACCELERATOR_UI` | `INDIRECT` | `ACCELERATOR_UI`인 extension을 `requires-extension`으로 요구함 |

라벨이 정해진 뒤에도 해당하는 다른 근거 코드는 모두 기록합니다. 근거 하나에 한 행이며, `detail`에 개수와 예(최대 3개)를, `path_or_source`에 첫 번째 파일을 적습니다.

### Controller 판정

이름이 `Controller.java`로 끝나는 파일만 읽습니다(주석은 지우고 봄).

1. `@Controller`나 `@RestController`가 있거나, 상위 클래스 이름이 `Controller`로 끝나는 클래스만 Controller로 봅니다.
2. **REST**: `@RestController`, 클래스에 붙은 `@ResponseBody`, 패키지에 `.v2`, `io.swagger.*` import, 이름이 `WsDTO`로 끝나는 타입의 import 중 하나라도 있으면 REST입니다. REST는 근거가 되지 않습니다.
3. **ACCELERATOR_MVC**: REST가 아니고 다음 중 하나라도 있으면 Accelerator와 연결된 MVC Controller입니다. `controllers.csv`의 `accelerator_ties`에 무엇이 맞았는지 적습니다.
   - `acceleratorstorefrontcommons`/`addonsupport`의 Controller 상위 클래스를 상속(`AbstractPageController`, `AbstractCmsComponentController`, `AbstractAddOnPageController` 등. 목록은 [AcceleratorClassifier.java](src/com/sapcommerce/accelerator/AcceleratorClassifier.java)의 `ACCELERATOR_BASE_CONTROLLERS`)
   - `de.hybris.platform.acceleratorstorefrontcommons.*`, `de.hybris.platform.addonsupport.*` import
   - JSP 뷰 이름을 돌려주는 코드: `getViewForPage(`, `storeCmsPageInModel(`, `ControllerConstants.Views`, `REDIRECT_PREFIX`, `FORWARD_PREFIX`, `AddOnControllerConstants`, `"addon:/`, `"pages/`, `"fragments/`
4. **MVC**: 그 밖의 Controller.

### OCC extension

- `occ-extensions.csv`를 쓰면 `occ_label`이 `OCC_OFFICIAL`/`OCC_STRUCTURE`인 extension입니다. `OCC_RELATED`(가능성)는 OCC extension으로 보지 않습니다.
- 쓰지 않으면(찾지 못한 경우 포함) 내장 규칙입니다: 이름이 `commercewebservices`, `commercewebservicescommons`, `ycommercewebservices`, `webservicescommons`이거나, `occ` 또는 `occaddon`으로 끝나거나, `resources/occ/v2/` 아래에 파일이 있음.
- OCC extension의 Controller는 `controllers.csv`에 나오지만 근거가 되지 않습니다(`counted_as_evidence`=`false`). 다른 근거(JSP 등)는 그대로 봅니다.

## 결과 파일

실행마다 `reports/yyyyMMdd_HHmmss_고유값/` 폴더를 만듭니다. CSV는 UTF-8(BOM), CRLF, 모든 값에 따옴표를 붙입니다.

| 파일 | 내용 |
|---|---|
| `accelerator-extensions.csv` | **판정 결과(본 결과).** extension당 한 행, `target-extensions.csv` 순서 |
| `accelerator-evidence.csv` | 근거 하나당 한 행: `extension`, `accelerator_label`, `reason_code`, `tier`, `detail`, `path_or_source` |
| `controllers.csv` | Controller 파일 하나당 한 행: `relative_path`, `class_name`, `controller_type`(`ACCELERATOR_MVC`/`MVC`/`REST`), `extends`, `accelerator_ties`, `occ_extension`, `counted_as_evidence` |
| `read-failures.csv` | 읽지 못한 파일 |
| `summary.csv` | 사용한 입력, OCC 판단 방법(`occ_source`), 라벨별 개수, Controller 수, `inputs_complete`, `complete`, 경고 |

### `accelerator-extensions.csv`의 열

| 열 | 내용 |
|---|---|
| `extension`, `accelerator_label`, `reason_codes` | 이름, 라벨, 근거 코드(`;` 구분) |
| `occ_label` | `occ-extensions.csv`의 라벨, 또는 내장 규칙이면 `BUILTIN_OCC` |
| `selection_status`, `extension_relative_dir`, `platform_extension`, `web_module` | `resource-files.csv`에서 옮겨 적음 |
| `jsp_files`, `less_files`, `css_js_files` | 자기 파일(빌드 복사본 제외) 수. `css_js_files`는 Backoffice 등을 뺀 수 |
| `accelerator_mvc_controllers`, `mvc_controllers`, `rest_controllers` | 종류별 Controller 수(OCC extension 것 포함) |
| `addon_copies` | 이 extension에 복사되어 있는 extension(AddOn 등) |
| `copied_into` | 이 extension의 복사본을 가진 extension(Storefront) |
| `requires`, `dependents` | `extensioninfo.xml`의 `requires-extension`, 이 extension을 요구하는 extension(리소스 결과에 있는 것만) |
| `resource_report_status` | `target-extensions.csv`의 `status`(`SCANNED`, `NOT_ACTIVE` 등). 없으면 `IN_RESOURCE_FILES` 또는 `NOT_IN_RESOURCE_REPORT` |
| `evidence_count` | `accelerator-evidence.csv`의 행 수 |

## 한계

- 정적 판정입니다. 특히 `ACCELERATOR_UI_DEPENDENT`는 직접 요구만 봅니다(경로 전체는 extension-dependency-tree-analyzer로 확인).
- Controller는 파일 이름이 `Controller.java`로 끝나는 것만 봅니다. 클래스 계층을 따라가지 않으므로, 프로젝트 자체의 상위 클래스를 거쳐 Accelerator 클래스를 상속하면 `MVC`가 됩니다(이때도 `"pages/` 같은 뷰 이름이 있으면 `ACCELERATOR_MVC`).
- `TARGET_EXTENSIONS`로 대상을 좁히면, 대상 밖 extension의 `ACCELERATOR_UI` 여부(`DEPENDS_ON_ACCELERATOR_UI`에 씀)는 파일 구조와 `extensioninfo.xml`로만 판단합니다(Controller와 impex는 보지 않음).
- `FRONTEND_CANDIDATE`에는 hac처럼 Accelerator와 관계없는 관리 화면도 들어옵니다. `platform_extension`과 `extension_relative_dir`로 걸러 보세요.
- `css`/`js`를 쓰는 다른 화면(예: Backoffice 위젯을 `backoffice/` 밖에 둔 경우)은 `STATIC_WEB_RESOURCE`로 잡힙니다.

## 테스트

```powershell
.\test.cmd
```

임시 폴더에 가짜 extension 파일과 extension-resource-analyzer 결과를 만들어 확인합니다: 최신 결과 선택, 모든 라벨, 빌드 복사본(`STOREFRONT_ADDON_TARGET`, `INSTALLED_AS_ADDON`), Controller 판정(Accelerator 상속, 클래스의 `@ResponseBody`, OCC extension 제외, `testsrc`와 주석 무시), `extensioninfo.xml`의 주석 무시, impex, Backoffice css 제외, `occ-extensions.csv` 사용과 찾지 못할 때의 내장 규칙, 이름 지정.

## 소스 구조

```text
src/execute/
└── Execute.java                  실행 클래스: EDIT HERE 설정, 인자 처리, 콘솔 요약
src/com/sapcommerce/accelerator/
├── AcceleratorClassifier.java    입력 읽기, 근거 수집(파일 경로, Controller, extensioninfo.xml, impex), 라벨 판정
├── ReportLocator.java            입력 CSV 찾기(최신 결과 폴더 선택), summary.csv 읽기
├── ReportWriter.java             결과 폴더와 CSV 출력
└── Csv.java                      CSV 읽기(스트리밍)/쓰기
test/com/sapcommerce/accelerator/
└── AcceleratorClassifierTest.java JUnit 없이 실행하는 테스트
```
