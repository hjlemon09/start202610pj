# OCC API 관련 엑스텐션·리소스인지 판단하는 방법

## 문서 정보

- 작성일: 2026-12-16
- 대상 버전: SAP Commerce Cloud **2211-jdk21** (`migration_content.txt`의 `1-1-1.`). 근거는 2211 공식 문서를 기준으로 조사했다. 2211 문서에서 찾지 못한 내용은 2205 문서([O5] [O10] [O15])로 보충했다. 2211-jdk21 전용 문서에서 따로 확인한 것은 아니다.
- 목적: 프로젝트에 있는 엑스텐션이 **OCC(REST 웹 서비스)용인지 먼저 구분**하고, 그다음 **필요한지 아닌지 검토**할 수 있게 한다.
- 대상: SAP 공식 문서에 나오는 엑스텐션은 물론, **공식 문서에 나오지 않는 엑스텐션**(어떤 경위로 들어왔는지 모르지만 지금 있는 것)도 포함한다.
- 범위: 소스 폴더와 설정 파일을 보고 정적으로 판단하는 방법. 서버를 띄워 실제 API를 호출해 확인하는 방법은 다루지 않는다.
- 입력 자료:
  - [이행 조사 목차](../migration_content.txt)(`migration_content.txt`): 대상 버전
  - extension-analyzer의 결과(`localextensions.xml`, `extensioninfo.xml`): `extension-activation.csv`, `dependencies.csv`, `reverse-dependencies.csv`
  - extension-resource-analyzer의 결과: `resource-files.csv`
- 근거 표시: SAP 공식 문서에 적힌 내용에는 출처 번호([O1] 등)를 단다. 공식 문서의 규칙이나 예시에서 이 문서가 끌어낸 판단에는 **「이 문서의 판단」**이라고 적는다.
- deprecated 표시: deprecated된 AddOn 방식 OCC를 다루는 공식 문서([O2 (deprecated)][o2], [O3 (deprecated)][o3], [O4 (deprecated)][o4], [O16 (deprecated)][o16])는 참조할 때마다 번호 옆에 `(deprecated)`를 붙인다.

---

## 1. 결론

### 1-1. 판단 카테고리(분류 라벨)

| 라벨 | 뜻 | 확실도 |
|---|---|---|
| `OCC_OFFICIAL` | 공식 문서에 OCC 엑스텐션이나 OCC AddOn으로 나온다 | 확정 |
| `OCC_STRUCTURE` | 공식 문서에 이 엑스텐션의 설명은 없지만, OCC 엑스텐션이나 OCC AddOn의 구조 규칙에 맞는다 | 확정 |
| `OCC_RELATED` | 구조 규칙에는 맞지 않지만 OCC 모듈에 의존하거나 OCC 전용 요소를 쓴다 | 가능성 (사람이 확인) |
| `NOT_OCC` | 위 어느 것에도 해당하지 않는다 | 이 방법으로는 OCC 관련 근거가 없음 |
| `UNDETERMINED` | 엑스텐션의 파일 목록을 확인하지 못했고, 의존관계에서도 단서가 없다 | 판단 불가 (파일 목록을 만든 뒤 다시 판단) |

`OCC_RELATED`와 `NOT_OCC`는 정적 판단의 한계가 있다(7.).

### 1-2. 판단 흐름

위에서부터 차례로 확인해, 처음 해당하는 항목의 라벨로 정한다. 라벨이 정해진 뒤에도 남은 항목을 확인해, 해당하는 것을 근거로 함께 남긴다.

```text
1-2-1. 2.의 표에 있다 -------------------------------- 예 --> OCC_OFFICIAL
  | 아니요
  v
1-2-2. 이름이 occ로 끝나고 web-spring.xml이 있다 ----- 예 --> OCC_STRUCTURE
  | 아니요
  v
1-2-3. OCC 웹 서비스 엑스텐션에 설치된 AddOn이다 ----- 예 --> OCC_STRUCTURE
  | 아니요
  v
1-2-4. 1-2-2.의 조건이 한쪽만 맞는다 ----------------- 예 --> OCC_RELATED
  | 아니요
  v
1-2-5. OCC 모듈 의존 / OCC만 요구 / addonsrc 복사본 -- 예 --> OCC_RELATED
  | 아니요
  v
1-2-6. OCC 전용 요소가 있다 -------------------------- 예 --> OCC_RELATED
  | 아니요
  v
1-2-7. 파일 목록을 확인하지 못했다 ------------------- 예 --> UNDETERMINED
  | 아니요
  v
1-2-8. NOT_OCC
```

- 1-2-1. 2.의 표(공식 문서에 OCC용으로 나오는 엑스텐션)에 있다 → `OCC_OFFICIAL` (2.)
- 1-2-2. 이름이 `occ`로 끝나고, `resources/occ/v2/<이름>/web/spring/*-web-spring.xml`이 있다 → `OCC_STRUCTURE` (3-1.)
- 1-2-3. `acceleratoraddon` 폴더가 있고, OCC 웹 서비스 엑스텐션의 `extensioninfo.xml`에 `requires-extension`으로 들어간 AddOn이다 → `OCC_STRUCTURE` (3-2.)
- 1-2-4. 1-2-2.의 두 조건 중 한쪽만 맞는다 → `OCC_RELATED` (3-1.)
- 1-2-5. `commercewebservices` 또는 `commercewebservicescommons`에 의존하거나, OCC 엑스텐션만이 이 엑스텐션을 요구하거나, `web/addonsrc/<OCC AddOn 이름>/`이 있다 → `OCC_RELATED` (3-3.)
- 1-2-6. `@WsDTOMapping`, `AbstractCustomMapper`, `fieldMapper` 등 OCC 전용 요소가 있다 → `OCC_RELATED` (3-4., 5.)
- 1-2-7. 위 어느 것에도 해당하지 않고, 엑스텐션의 파일 목록을 확인하지 못했다 → `UNDETERMINED`
- 1-2-8. 위 어느 것에도 해당하지 않는다 → `NOT_OCC`

분류가 끝나면 엑스텐션마다 라벨과 근거에 6.의 정보를 붙여, 필요 여부 검토로 넘긴다.

이 절차는 [occ-extension-classifier](../../javaTool/occ-extension-classifier/README.md)로 자동 판정할 수 있다. 그 도구는 extension-analyzer와 extension-resource-analyzer의 결과를 읽어 엑스텐션마다 라벨과 근거를 CSV로 낸다.

---

## 2. 공식 문서에 나오는 엑스텐션

아래 표의 엑스텐션은 `OCC_OFFICIAL`로 분류한다. 근거 열의 문서가 그 엑스텐션을 OCC 엑스텐션, OCC AddOn, 또는 그 템플릿으로 설명한다.

| 엑스텐션 | 역할 | deprecated | 근거 |
|---|---|---|---|
| `commercewebservices` | Commerce Facade의 일부를 REST 웹 서비스로 공개한다. Spring MVC 기반. 상품·사용자·장바구니·주문 등 공통 커머스 기능의 OCC 서버이고, OCC 엑스텐션은 이 엑스텐션에 의존해 그 웹 컨텍스트에 통합된다 | | [O1] [O8] [O9] |
| `commercewebservicescommons` | 웹 서비스 캐시 제어, 데이터 매핑, 오류 정의. OCC에서 공개하는 DTO Bean 정의와, Model과 DTO 사이의 매퍼가 이 엑스텐션에 있다 | | [O3 (deprecated)][o3] [O8] |
| `yocc` | OCC 엑스텐션을 만드는 템플릿. 만든 엑스텐션은 이름이 `occ`로 끝나야 하고 `commercewebservices`에 의존한다 | | [O1] [O15] |
| `cmsocc` | CMS 페이지·컴포넌트를 OCC로 조회한다. `cmsfacades`(CMS 로직), `cmswebservices`(CMS 관련 REST 계층)와는 별개의 엑스텐션이다 | | [O10] [O11] |
| `b2bocc` | B2B 기능을 OCC로 공개한다 | | [O8] |
| `acceleratorocc` | Core Accelerator 기능을 OCC로 공개한다. 2211 API 문서의 SOP 결제와 merchant callback 설명이 이 엑스텐션과 연결된다 | | [O12] [O13] |
| `customerticketingocc` | 고객문의(Customer Service) 기능의 OCC. Composable Storefront의 Customer Service 기능을 쓰려면 필요하다 | | [O14] |
| `ycommercewebservices`, `ycommercewebservicestest` | AddOn 방식 OCC의 템플릿 엑스텐션과 그 테스트 엑스텐션 | ✓ | [O2 (deprecated)][o2] [O3 (deprecated)][o3] [O8] [O16 (deprecated)][o16] |
| `yoccaddon` | OCC AddOn을 만드는 템플릿 | ✓ | [O4 (deprecated)][o4] |
| `acceleratorwebservicesaddon`, `cmsoccaddon`, `b2boccaddon`, `consignmenttrackingoccaddon`, `savedorderformsoccaddon`, `occ-addon-converter` | 삭제 예정인 OCC AddOn과 관련 엑스텐션 | ✓ | [O2 (deprecated)][o2] [O8] [O16 (deprecated)][o16] |

- deprecated: AddOn 방식 OCC v2는 2205부터 deprecated이고 삭제 일정이 발표되어 있다. SAP는 extension 방식 구현을 권장한다. [O2 (deprecated)][o2] [O16 (deprecated)][o16]
- `cmsocc`와 `yocc`의 개별 페이지([O10] [O15])는 2205 문서다. `cmsocc`의 2211 역할은 [O11]로 확인했다.
- `webservicescommons`(Web Services Commons 모듈)는 이 표에 넣지 않는다. OCC 전용인지는 공식 문서에서 확인하지 못했다(3-3.).
- 위 표는 이번 조사에서 공식 문서로 확인한 엑스텐션 전부다. 표에 없는 엑스텐션은 3.의 규칙으로 판단한다.

---

## 3. 공식 문서에 나오지 않는 엑스텐션

2.의 표에 없는 엑스텐션은 아래 순서로 판단한다. 해당하는 단계가 나오면 그 단계의 라벨로 정한다. 라벨이 정해진 뒤에도 남은 단계를 확인해, 해당하는 것을 근거로 함께 남긴다(6.).

| 단계 | 해당하면 | 해당하지 않으면 |
|---|---|---|
| 3-1. OCC 엑스텐션의 구조에 맞는가 | `OCC_STRUCTURE` | 3-2. |
| 3-2. OCC AddOn으로 설치되어 있는가 | `OCC_STRUCTURE` | 3-3. |
| 3-3. OCC 모듈에 의존하는가 | `OCC_RELATED` | 3-4. |
| 3-4. OCC 전용 요소를 쓰는가 | `OCC_RELATED` | `NOT_OCC`. 엑스텐션의 파일 목록을 확인하지 못했다면 `UNDETERMINED` |

- 3-1.의 두 조건 중 한쪽만 맞으면, 그것을 `OCC_RELATED`의 단서로 남기고 3-2.로 진행한다. 3-2.에서 `OCC_STRUCTURE`가 되지 않으면 `OCC_RELATED`로 분류한다.
- 3-1.과 3-2.는 공식 문서가 정한 OCC 연결 방법(새 방식인 OCC 엑스텐션, 이전 방식인 OCC AddOn)의 구조 규칙이다. 3-3.과 3-4.는 그 규칙에 맞지 않는 것에서 단서를 찾는 이 문서의 판단이다.

### 3-1. OCC 엑스텐션의 구조에 맞는가 → `OCC_STRUCTURE`

공식 문서의 규칙은 다음과 같다. [O1]

- OCC 엑스텐션은 `yocc` 템플릿으로 extgen해서 만들고, **이름은 `occ`로 끝나야 한다**(예: `xyzocc`).
- OCC 엑스텐션은 웹 엑스텐션이 아니며, 자체 웹 컨텍스트가 없다.
- `commercewebservices`의 Spring 설정에는 모든 OCC 엑스텐션의 Bean 정의를 읽는 import 문이 있다.

```xml
<import resource="classpath*:/occ/v2/*occ/web/spring/*-web-spring.xml"/>
```

**이 문서의 판단**: 다음 두 조건을 모두 만족하면 `OCC_STRUCTURE`로 분류한다.

- 3-1-1. 이름이 `occ`로 끝난다.
- 3-1-2. `resources/occ/v2/<엑스텐션 이름>/web/spring/` 아래에 `-web-spring.xml`로 끝나는 파일이 있다.

두 조건이 다 필요한 이유는 다음과 같다.
- 이름만 `occ`로 끝나고 3-1-2.의 파일이 없으면, 위 import에 걸리는 설정이 없다.
- 3-1-2.의 파일이 있어도 이름이 `occ`로 끝나지 않으면, import 패턴(`*occ`)에 맞지 않는다.

한쪽만 맞으면 `OCC_RELATED`의 단서로 남기고 3-2.로 진행한다. 3-2.에서 `OCC_STRUCTURE`가 되지 않아 `OCC_RELATED`로 분류되면, 만들다 만 것인지 다른 용도인지 사람이 확인한다.

### 3-2. OCC AddOn으로 설치되어 있는가 → `OCC_STRUCTURE`

공식 문서의 규칙은 다음과 같다. [O4 (deprecated)][o4]

- OCC AddOn은 `yoccaddon` 템플릿으로 extgen해서 만든다.
- `addoninstall`에서 `-DaddonStorefront.ycommercewebservices=<OCC 웹 서비스 엑스텐션>`을 지정해 설치한다.
- `addoninstall` 스크립트는 **Commerce Web Services의 `extensioninfo.xml`에 AddOn 항목을 추가**한다.
- AddOn의 `resources/<AddOn 이름>/web/spring/<AddOn 이름>-web-spring.xml`에 OCC 웹 서비스의 웹 컨텍스트에 추가되는 Bean을 정의한다.

**이 문서의 판단**: 먼저 그 엑스텐션이 AddOn인지 확인한다. AddOn은 웹 부분을 `acceleratoraddon` 폴더에 둔다. [O4 (deprecated)][o4] OCC 웹 서비스 엑스텐션은 AddOn이 아닌 엑스텐션도 `requires-extension`으로 요구할 수 있으므로, `acceleratoraddon` 폴더가 없는 엑스텐션은 이 규칙으로 판단하지 않는다.

그다음, AddOn이 어느 쪽에 설치됐는지는 **어느 엑스텐션의 `extensioninfo.xml`에 `requires-extension`으로 들어가 있는지**로 구분한다.

| AddOn을 `requires-extension`으로 가진 엑스텐션 | 분류 |
|---|---|
| `commercewebservices`, 또는 `ycommercewebservices`로 만든 프로젝트의 웹 서비스 엑스텐션 | `OCC_STRUCTURE` (OCC AddOn) |
| storefront 엑스텐션 (예: `mstorefront`) | storefront AddOn. OCC 관련 단서가 따로 없으면 `NOT_OCC` |
| 둘 다 | `OCC_STRUCTURE`. storefront 쪽에도 설치되어 있다는 것을 근거에 함께 남긴다 |

`addoninstall` 실행 이력은 남지 않으므로, 실제 `extensioninfo.xml`을 확인한다.

`ycommercewebservices`로 만든 프로젝트의 웹 서비스 엑스텐션은 이름이 자유이므로 이름으로는 찾을 수 없다. **이 문서의 판단**: 3-3.의 의존관계와 4.의 경로(`web/addonsrc` 등)로 찾는다.

### 3-3. OCC 모듈에 의존하는가 → `OCC_RELATED`

공식 문서에 따르면, 엑스텐션이 다른 엑스텐션의 타입이나 기능을 쓸 때 `extensioninfo.xml`에 `requires-extension`으로 의존을 선언한다. [O7]

**이 문서의 판단**: 다음 중 하나에 해당하면 `OCC_RELATED`로 분류한다.

| 단서 | 이유 |
|---|---|
| `commercewebservices` 또는 `commercewebservicescommons`를 `requires-extension`으로 가진다 | OCC의 기능이나 DTO·매퍼를 쓰려고 의존했을 가능성이 높다 |
| 이 엑스텐션을 요구하는 쪽이 OCC 엑스텐션(`OCC_OFFICIAL`, `OCC_STRUCTURE`)뿐이다 | OCC를 위한 부품일 가능성이 높다 |
| `web/addonsrc/<OCC AddOn 이름>/`(OCC AddOn의 빌드 복사본)을 가지고 있다 | OCC AddOn이 설치된 OCC 웹 서비스 엑스텐션일 가능성이 있다(4-3.) |

- `webservicescommons`(Web Services Commons 모듈)에 대한 의존만으로는 OCC로 보지 않는다. 이 모듈이 OCC 전용인지는 공식 문서에서 확인하지 못했다.
- 의존관계는 extension-analyzer의 `extension-activation.csv`(`dependencies`), `dependencies.csv`, `reverse-dependencies.csv`로 확인할 수 있다.

### 3-4. OCC 전용 요소를 쓰는가 → `OCC_RELATED`

3-1.~3-3.에 해당하지 않으면 파일 내용에서 OCC 전용 요소를 찾는다(5.). 하나라도 있으면 `OCC_RELATED`로 분류한다. 아무것도 없으면 `NOT_OCC`다. 단, 엑스텐션의 파일 목록을 확인하지 못했다면 `UNDETERMINED`다.

---

## 4. 파일 경로로 판단하기

엑스텐션 안에서 어느 파일이 OCC 부분인지 경로로 구분한다. 4-1.과 4-2.의 경로는 3-1.(OCC 엑스텐션의 구조), 3-2.(AddOn인지)의 조건이고, 4-3.은 3-2.에서 OCC 웹 서비스 엑스텐션을 찾을 때와 3-3.의 단서에 쓴다. 분류를 마친 뒤, 어느 파일이 OCC 부분인지 볼 때도 쓴다.

### 4-1. OCC 엑스텐션 안의 위치

| 위치 | 내용 | 근거 |
|---|---|---|
| `src/` | REST Controller와 관련 클래스. `<엑스텐션 패키지>.controllers` 패키지의 Controller는 Commerce Web Services의 Spring 웹 컨텍스트에 자동으로 추가된다 | [O1] |
| `resources/occ/v2/<엑스텐션 이름>/web/spring/*-web-spring.xml` | `commercewebservices`의 웹 컨텍스트에 import되는 Bean 정의 | [O1] |
| `resources/occ/v2/<엑스텐션 이름>/messages` | OCC 엑스텐션의 다국어 메시지 | [O1] |
| `resources/impex` | 규칙에 맞을 때만 로드되는 ImpEx. OCC 전용이라고는 할 수 없다 | [O1] |

### 4-2. OCC AddOn 안의 위치

| 위치 | 내용 | 근거 |
|---|---|---|
| `resources/<AddOn 이름>/web/spring/<AddOn 이름>-web-spring.xml` | OCC 웹 서비스의 웹 컨텍스트에 추가되는 AddOn 웹 컨텍스트 | [O4 (deprecated)][o4] |
| `acceleratoraddon/web/src` | Controller. `<AddOn 패키지>.controllers` 패키지면 Commerce Web Services의 Spring 웹 컨텍스트에 자동으로 추가된다 | [O4 (deprecated)][o4] |

### 4-3. 빌드 때 복사되어 생기는 파일

빌드할 때 AddOn의 `acceleratoraddon` 폴더의 파일이 설치 대상 엑스텐션으로 복사된다. 복사되는 곳은 다음 두 곳이다. [O4 (deprecated)][o4]

- `web/addonsrc`: 소스 코드
- `web/webroot/WEB-INF/<resourceDir>/addons`: 메시지 번들(`messages`), 캐시 설정(`cache`) 등

**이 문서의 판단**: OCC 웹 서비스 엑스텐션 안의 `web/addonsrc/<AddOn 이름>/`은 OCC AddOn의 복사본이다. 원본은 AddOn 쪽에 있으므로 원본 쪽에서 판단한다. extension-resource-analyzer의 `resource-files.csv`에서는 `generated_source`=`TRUE`, `original_extension`=AddOn 이름으로 나온다. 반대로, 이름을 모르는 엑스텐션 안에 `web/addonsrc/<OCC AddOn 이름>/`이 있으면 그 엑스텐션이 OCC 웹 서비스 엑스텐션일 가능성이 있다(3-2., 3-3.).

---

## 5. 파일 내용으로 판단하기 (Java, Spring XML)

| 찾을 것 | 의미 | 근거 |
|---|---|---|
| `@WsDTOMapping` 어노테이션 | 웹 서비스 매핑 전용 Orika converter, mapper, filter. `DefaultDataMapper`는 이 어노테이션이 붙은 Bean만 등록한다 | [O5] |
| `AbstractCustomMapper`를 상속한 클래스 | 웹 서비스 매핑용 커스텀 mapper (`webservicescommons`) | [O5] |
| Spring XML의 `<bean parent="fieldMapper">` | 웹 서비스 매핑의 필드 이름 매핑 | [O5] |
| `...WsDTO` 클래스를 반환하는 Controller | OCC 응답 DTO를 반환하는 REST Controller | [O1] [O4 (deprecated)][o4] (예시 코드) |

**이 문서의 판단**: `WsDTO`로 끝나는 클래스 이름은 공식 문서의 예시(`NewResourceWsDTO`, `PaymentDetailsWsDTO`, `SpellingSuggestionWsDTO`)에서 쓰이는 이름 규칙이다. 다만 이름 규칙을 강제하는 근거는 찾지 못했으므로, **단서로만 쓰고 확정 근거로 쓰지 않는다.**

### OCC 전용으로 분류하지 않는 것

| 대상 | 이유 | 근거 |
|---|---|---|
| Facade, Data 객체, Converter·Populator | OCC는 Commerce Facade를 REST로 공개하는 쪽이고, Facade는 Converter·Populator로 Data 객체를 만든다. Accelerator storefront도 같은 Facade를 쓴다 | [O1] [O3 (deprecated)][o3] [O6] |
| Accelerator 화면 리소스 (`jsp`, `tag`, `less` 등) | storefront의 화면 리소스. OCC AddOn에서는 이 부분이 필요하지 않을 수 있다고 공식 문서에 적혀 있다 | [O4 (deprecated)][o4] |

---

## 6. 필요 여부 검토로 넘길 정보

분류는 검토의 입구일 뿐이고, 필요한지는 따로 판단한다. 검토할 때 쓸 수 있게 엑스텐션마다 다음을 함께 기록한다.

| 기록할 것 | 확인 방법 | 검토에서의 쓰임 |
|---|---|---|
| 분류 라벨과 근거 | 2., 3. | 근거가 공식 문서인지, 구조인지, 단서뿐인지 |
| 활성화된 경위 | extension-analyzer `extension-activation.csv`의 `selection_status`(`EXPLICIT`/`AUTOLOAD`/`PLATFORM`/`DEPENDENCY`/`NOT_SELECTED`/`UNKNOWN`)와 `selected_by` | `localextensions.xml`에 직접 적혀 있는지, 다른 엑스텐션의 의존이나 자동 로딩으로 들어왔는지. 어떤 경위로 들어왔는지 모를 때 출발점이 된다. `NOT_SELECTED`면 활성화되지 않은 엑스텐션이므로, 빼도 되는지 검토 대상이 된다. `UNKNOWN`이면 설정이나 스캔에 문제가 있어 활성 여부를 판단하지 못한 것이다 |
| 이 엑스텐션을 요구하는 엑스텐션 | `reverse-dependencies.csv`, `extension-activation.csv`의 `selected_dependent_count` | 빼면 영향을 받는 엑스텐션 |
| 이 엑스텐션이 요구하는 엑스텐션 | `dependencies.csv` | 같이 따라 들어오는 엑스텐션 |
| 위치 | `extension-activation.csv`의 `relative_dir`, `platform_extension` | SAP 배포물인지 프로젝트가 만든 것인지 구분하는 단서 |
| OCC AddOn이면 deprecated 여부 | [O2 (deprecated)][o2] | AddOn 방식 OCC v2는 2205부터 deprecated이고 삭제 일정이 발표되어 있다 |

**이 문서의 판단**: 위치는 단서일 뿐이다. 프로젝트가 SAP 배포물을 복사해 `bin/custom` 아래에 둔 경우도 있으므로 위치만으로 출처를 정하지 않는다.

---

## 7. 한계

- 정적 판단이다. 실제로 API가 노출되는지는 서버를 띄워 호출하거나 API 문서 화면으로 확인해야 한다.
- 3-1.의 import 패턴은 `commercewebservices`의 기본 Spring 설정 기준이다. 프로젝트에서 웹 컨텍스트 설정을 바꿨다면 그 설정을 따로 확인한다. Controller를 `controllers` 패키지 밖에 둔 경우도 웹 컨텍스트 설정을 바꿨을 가능성이 있다. [O1] [O4 (deprecated)][o4]
- 5.의 요소가 없는 OCC 클래스도 있을 수 있다. 5.는 "있으면 OCC 관련"이지 "없으면 OCC가 아님"이 아니다. 따라서 `NOT_OCC`는 "이 방법으로는 OCC 관련 근거를 찾지 못했다"는 뜻이다.
- `OCC_RELATED`는 확정이 아니다. 사람이 소스를 보고 확인한다.

## 출처

| 번호 | 문서 | 이 문서에서 쓴 내용 |
|---|---|---|
| [O1] | [Creating an OCC Extension for OCC Web Services (2211)][o1] | `commercewebservices`의 역할, OCC 엑스텐션 이름 규칙, 디렉터리 구조, import 패턴, `controllers` 패키지 |
| [O2 (deprecated)][o2] | [Deprecated AddOn-Based OCC V2 Extensions - Removal from SAP Commerce Cloud 2211 in 2027][o2] | AddOn 방식 OCC v2의 deprecated와 삭제 예정 AddOn 이름 |
| [O3 (deprecated)][o3] | [OCC AddOn-based Architecture (2211)][o3] | `commercewebservicescommons`, `ycommercewebservices`, `ycommercewebservicestest`의 역할, Controller → Facade → DTO 변환 흐름 |
| [O4 (deprecated)][o4] | [Creating an AddOn for OCC Web Services (2211)][o4] | OCC AddOn 구조, `yoccaddon`, `addoninstall`, 빌드 때 복사되는 위치 |
| [O5] | [Extending Orika (2205)][o5] | `@WsDTOMapping`, `AbstractCustomMapper`, `fieldMapper` |
| [O6] | [Converters and Populators][o6] | Facade, Data 객체, Converter·Populator의 관계 |
| [O7] | [Extension Dependencies][o7] | `requires-extension`의 의미(다른 엑스텐션의 타입과 기능에 의존) |
| [O8] | [Extensions and AddOns (2211)][o8] | `commercewebservices`, `commercewebservicescommons`, `b2bocc`, 구형 OCC AddOn과 템플릿의 역할 |
| [O9] | [OCC Extension-Based Architecture (2211)][o9] | `commercewebservices`와 OCC 엑스텐션의 의존, 웹 컨텍스트 통합 구조 |
| [O10] | [cmsocc Extension (2205)][o10] | `cmsocc`가 CMS 페이지·컴포넌트를 OCC로 조회하는 엑스텐션이라는 것 |
| [O11] | [WCMS Module Architecture (2211)][o11] | `cmsocc`, `cmsfacades`, `cmswebservices`의 역할 구분 |
| [O12] | [acceleratorocc Extension (2211)][o12] | `acceleratorocc`가 Core Accelerator 기능을 OCC로 공개한다는 것 |
| [O13] | [Commerce Webservices API (2211)][o13] | SOP 결제와 merchant callback 설명과 `acceleratorocc`의 연결 |
| [O14] | [Customer Service (Composable Storefront 2211)][o14] | Customer Service 기능에 `customerticketingocc`가 필요하다는 것 |
| [O15] | [yocc Extension (2205)][o15] | OCC 엑스텐션 템플릿, 이름의 `occ` 접미사, `commercewebservices` 의존 |
| [O16 (deprecated)][o16] | [Omni Commerce Connect (2211)][o16] | AddOn 방식 OCC v2의 deprecated 상태와 extension 방식 구현 권장 |

[o1]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8ef2d8d7baf1443dbed3affb49606adf.html
[o2]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/4a4f5d0d120340fc837106e68b894d74.html
[o3]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8c187271866910149a22ac90eadaa3ad.html
[o4]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8b96a80f8669101482d4f3c1e27b4eb6.html
[o5]: https://help.sap.com/docs/SAP_COMMERCE/9d346683b0084da2938be8a285c0c27a/47f279e6520c4f15840f1254573b8a26.html
[o6]: https://help.sap.com/docs/SAP_COMMERCE/9d346683b0084da2938be8a285c0c27a/8b937ff886691014815fcd31ff1de47a.html
[o7]: https://help.sap.com/docs/SAP_COMMERCE/b490bb4e85bc42a7aa09d513d0bcb18e/8bbf3a9d86691014aa4189bf3ac0eb88.html
[o8]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/8bc0c14886691014a0d4f274a720596f.html
[o9]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/d46d19516961438f8939718e87ed787b.html?locale=en-US
[o10]: https://help.sap.com/docs/PRODUCT_ID/9d346683b0084da2938be8a285c0c27a/b5a3f3e726424689867ecbbd7de22230.html
[o11]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/4cf11877c72143419a948f06943c62d3.html
[o12]: https://help.sap.com/docs/PRODUCT_ID/7e47d40a176d48ba914b50957d003804/bb335304972d47a2857b941741d3a3d3.html?locale=en-US&state=PRODUCTION&version=v2211
[o13]: https://help.sap.com/doc/02b60a4c6e774a73aa55b15886d75016/2211/en-US/index.html
[o14]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/7ecc65667bf34f19a2d4917fc18642f7.html
[o15]: https://help.sap.com/docs/SAP_COMMERCE/9d346683b0084da2938be8a285c0c27a/9136088a207c4fc1bb5ec2b53c462b23.html
[o16]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8c19ab00866910148f87bf32d4a60d38.html?locale=en-US&q=occ
