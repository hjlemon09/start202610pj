# 1-2-1. Composable Storefront 사용을 위한 localextensions.xml 구성 조사

## 문서 정보

- 조사일: 2026-12-01
- 병합: 2026-12-18에 별도로 조사했던 `1-2-1_composable-storefront-required-extensions.md`(공식 설치 가이드와 SAP 공식 샘플 저장소 기준의 조사)를 이 문서에 병합했다. 그 문서의 근거 번호 `(*1)`~`(*13)`은 이 문서의 출처 ID로 바꿨다(같은 문서는 기존 ID, 새 문서는 [S21][s21]~[S31][s31]). [S32][s32]는 병합 후 4-2.의 근거를 확인하며 추가했다. [S33][s33]~[S38][s38]은 2026-12-18에 6-3.(deprecated JSP 엑스텐션의 대응표)을 작성하며 추가했다.
- 대응 항목: `migration_content.txt`의 `1-2-1.`
- 대상: SAP Commerce **2211-jdk21**에서 기존 Accelerator 프로젝트를 유지하며 Composable Storefront용 백엔드 API를 구성하는 로컬 개발 환경
- 입력 자료:
  - [이행 조사 목차](../migration_content.txt)(`migration_content.txt`): 대상 버전, 대응 항목 `1-2-1.`, 조사 전제(`1-1-1.`, `1-1-2.`)
  - [현행 활성 엑스텐션 목록](../accelerator_extension_activated_list.txt)(`accelerator_extension_activated_list.txt`): 현행에 활성으로 기록된 엑스텐션과 그 항목 번호
- 범위: 명시 등록할 엑스텐션, 이미 활성으로 기록된 엑스텐션, 자동 로딩 의존성, 기능별 선택 구성
- 범위 밖: 실제 SAP 설치본 수정·빌드·기동, 데이터 이행 상세, 프런트엔드 구현, CCv2의 `manifest.json` 상세 작성
- deprecated 표시: deprecated된 AddOn 방식 OCC를 다루는 공식 문서([S18 (deprecated)][s18])는 참조할 때마다 번호 옆에 `(deprecated)`를 붙인다.

## 1. 결론

현재 제공된 활성 목록을 기준으로, **가장 먼저 추가 여부를 확인할 엑스텐션은 `cmsocc`**이다. 기본 OCC 서버인 `commercewebservices`, B2B OCC인 `b2bocc`, JDK 21용 OAuth 엑스텐션 3개는 이미 목록에 기재되어 있다.

표준 Composable Storefront의 기본 커머스 API와 CMS 기반 화면을 구성할 때에는 **`commercewebservices`와 `cmsocc`를 기능 진입점으로 관리**하고, B2B API를 사용하는 경우 **`b2bocc`를 함께 유지·확인**하는 구성이 적절하다. 이 명시 등록 방식은 공식 문서의 역할·설치 안내·로딩 규칙을 종합한 **본 프로젝트용 구성 제안**이다. SAP가 모든 사이트에 동일한 최소 3종을 반드시 직접 등록하라고 규정한 목록은 아니다. [S01][s01] [S02][s02] [S03][s03] [S04][s04] [S05][s05]

Composable Storefront 자체는 Angular 기반 프런트엔드이다. `localextensions.xml`에는 그 프런트엔드가 호출할 Commerce 백엔드 구성을 등록하며, Angular 라이브러리 설치와는 별도 작업이다. [S01][s01]

SAP는 "Composable Storefront에 필요한 최소 엑스텐션 목록"을 따로 내놓지 않는다. 공식 설치 가이드는 **표준 recipe(2211-jdk21은 `cx_features_enabled`, 2211(JDK17)은 `cx`)를 복사해 `spartacussampledata`만 추가**하는 방식이다(3-3. 참조). [S21][s21] [S22][s22] 그래서 이 문서는 공식 가이드와 엑스텐션 문서가 Composable Storefront 또는 OCC에 필요하다고 명시한 엑스텐션, 그리고 SAP 공식 샘플 저장소의 `localextensions.xml`(3-5. 참조)을 현행 활성 목록과 대조해 판단했다. [S28][s28]

| 구분 | 현행에 대한 결론 |
|---|---|
| 기본 OCC | `commercewebservices`는 이미 활성 목록에 있다. 실제 로딩을 확인하고 유지한다. 중복 추가하지 않는다. |
| Storefront 소비용 CMS OCC | `cmsocc`는 목록에 없다. 실제로 미로딩이고 이를 대체하는 커스텀 API도 없다면 명시 추가한다. |
| B2B OCC | `b2bocc`와 `b2bwebservicescommons`는 이미 목록에 있다. B2B API 사용에 맞춰 유지·검증한다. |
| OAuth | `authorizationserver`, `resourceserver`, `oauth2commons`는 이미 목록에 있다. 기본 구성·자동 로딩 여부를 확인하며, 신규 추가 대상으로 반복 기재하지 않는다. |
| 조건부 API | `acceleratorocc`, `assistedservicewebservices`, `customerticketingocc` 등은 실제 사용하는 기능에 맞춰 추가한다. |
| 샘플 데이터 | 기존 사이트를 이행한다는 이유만으로 `spartacussampledata`를 일률 필수로 추가하지 않는다. 개발·검증 환경에서 `-spa` 샘플 사이트를 쓰는 경우에만 추가한다(6-1. 참조). |

**`cmsocc` 한 개를 추가하면 전체 이행이 끝난다는 뜻은 아니다.** 이 결론은 엑스텐션 구성 차이에 대한 판단이며, CMS 데이터·인증·CORS·기능별 API와 커스텀 로직 검증이 별도로 필요하다.

## 2. 조사 전제와 현행 자료의 한계

- 2-1. `migration_content.txt`의 `1-1-1.`은 설치 버전을 `2211-jdk21`로 지정한다. 따라서 JDK 17 기반 2211 또는 2205의 OAuth 설정을 그대로 적용하지 않는다.
- 2-2. `1-1-2.`에는 Composable Storefront용 표준 엑스텐션이 비활성이라는 전제가 있지만, 별도의 활성 목록에는 `commercewebservices`, `b2bocc`, OAuth 3개가 이미 기재되어 있다. **이 문서는 활성 목록에 기재된 상태를 기준으로 차이를 조사**하며, 실제 환경의 어느 상태가 맞는지는 확인해야 한다.
- 2-3. 활성 목록은 사람이 정리한 텍스트이다. 실제 `localextensions.xml`, 배포본의 각 `extensioninfo.xml`, 빌드의 최종 로딩 목록, 서버의 API 응답은 이번 조사에서 확인하지 않았다.
- 2-4. 따라서 **목록 미기재와 실제 비활성은 동일하지 않다.** 커스텀 엑스텐션의 의존성 또는 경로 자동 로딩으로 이미 포함됐을 가능성이 있다.
- 2-5. Composable Storefront의 구체적인 프런트엔드 버전과 Commerce의 `2211-jdk21.x` 업데이트 번호는 미확정이다. 기능별 API와 인증 호환성은 해당 조합으로 확정한다. SAP도 프런트엔드·백엔드의 호환성과 기능별 API 제공 버전을 구분한다. [S17][s17]

## 3. 기능상 필수와 XML 명시 등록의 차이

### 3-1. 기본 로딩 규칙

SAP 공식 문서에 따르면, 이름으로 엑스텐션을 등록하려면 해당 엑스텐션을 찾을 수 있는 검색 경로를 먼저 설정한다. 명시된 엑스텐션의 `extensioninfo.xml`에 선언된 의존성은 검색 경로 안에서 자동으로 로드될 수 있다. 특정 경로의 `autoload="true"`는 그 경로의 엑스텐션을 일괄 로드하는 설정이다. [S04][s04]

따라서 아래 두 문장은 다르다.

- **기능상 필요:** 해당 API를 구현하는 엑스텐션이 최종 로딩 결과에 있어야 한다.
- **반드시 직접 표기:** 다른 의존성이나 자동 로딩으로 포함되는 경우에도 XML에 같은 이름을 별도 선언해야 한다.

본 문서에서는 운영할 API의 구성을 분명히 하기 위해 주요 기능 진입점을 명시하는 방식을 제안한다. **이미 로드되는 모든 하위 의존성까지 하나씩 다시 나열할 필요는 없다.** [S04][s04] [S05][s05]

### 3-2. Platform 기본 엑스텐션과 OAuth

SAP는 Platform 엑스텐션에 대한 기본 로딩·의존성 처리 규칙을 제공한다. 기본 동작을 비활성화한 구성에서는 필요한 엑스텐션을 직접 포함해야 하므로, 실제 `localextensions.xml`의 자동 로딩 설정을 함께 확인한다. **Platform 기본 로딩 설정과 개별 `<path>`의 디렉터리 자동 로딩을 혼동하지 않는다.** [S04][s04] [S05][s05]

JDK 21의 새 OAuth 구현은 `oauth2`를 `authorizationserver`, `resourceserver`, `oauth2commons`로 대체하며, SAP는 새 엑스텐션들이 기본 구성에 포함된다고 설명한다. 현행 목록에서도 이 3개는 `bin/platform/ext/` 아래에 기재되어 있다. 따라서 **3개를 모두 신규로 직접 추가해야 한다고 결론 내릴 근거는 없다.** 기본 로딩을 비활성화했거나 실제 최종 로딩에서 빠진 경우에 한해 명시 등록 등의 보완을 한다. [S06][s06] [S07][s07]

### 3-3. 공식 설치 가이드의 구성 방법

2211-jdk21의 공식 설치 가이드는 다음 순서로 Composable Storefront용 Commerce를 구성한다. [S22][s22]

- 3-3-1. `spartacussampledata`를 받아 `hybris/bin/custom`에 둔다. 그 안의 `custom.properties`를 `installer/customconfig`로 옮긴다.
- 3-3-2. `custom.properties`에 다음 설정을 추가한다.
  - `authserver.oauthclientdetails.loginpageuri.allowed.hosts=localhost`: Composable Storefront의 자체 로그인 페이지를 허용
  - `cookies.SameSite.enabled=true`
  - `acceleratorservices.payment.sopmock.enabled=true`: 개발·스테이징 전용. production에서는 실제 PSP를 연동
- 3-3-3. `installer/recipes/cx_features_enabled`를 복사해 `cx_features_enabled_for_spa`를 만든다. 그 `build.gradle`에서 주석 처리된 `extName 'spartacussampledata'`의 주석을 해제한다.
- 3-3-4. `install.bat -r cx_features_enabled_for_spa`로 설정을 만들고, `initialize`, `start` 순으로 실행한다.
- 3-3-5. OAuth 클라이언트를 ImpEx로 등록한다. 2211-jdk21은 `public=true`, `loginPageUri`를 가진 public client(`mobile_android_public`)이고, 2211(JDK17)의 `clientSecret` 방식과 다르다.

2211(JDK17)도 절차는 같다. recipe가 `cx`(복사본 `cx-for-spa`)이고, OAuth 클라이언트는 `client-side`, `mobile_android`(secret 방식)이다. 2211(JDK17) 가이드는 `commercewebservices`처럼 OCC를 지원하는 엑스텐션을 포함하면 자체 샘플 데이터를 써도 된다고 설명한다. [S21][s21]

이 절차는 신규 설치와 `initialize`를 전제로 한다. 기존 DB를 가진 현행 시스템에 그대로 적용하는 절차로 제안하는 것은 아니다(6-1. 참조).

### 3-4. recipe 구성과 현행 구성의 차이

- 3-4-1. `cx_features_enabled`는 `cx`와 같은 모듈을 쓰고 feature toggle만 켠 recipe다(2211.4에서 추가). [S31][s31]
- 3-4-2. `cx`에는 모든 recipe 공통 모듈(Commerce Services, WCMS, Core Accelerator, Web Services Commons, Personalization, SmartEdit, OMS 등)이 들어간다. 여기에 B2B/B2C Accelerator, Assisted Service 등이 더해진다. [S31][s31]
- 3-4-3. `cx_old_occ` recipe는 OCC 엑스텐션 대신 AddOn 버전 OCC를 쓰는 변형이다. 즉 표준 `cx`는 **OCC 엑스텐션 방식**이다. [S31][s31]
- 3-4-4. `cmsocc`는 WCMS Module, `acceleratorocc`는 Core Accelerator Module에 속한다. 둘 다 공통 모듈이라 모든 recipe에 들어 있다. 현행 시스템은 recipe가 아니라 프로젝트의 `localextensions.xml`로 구성되어 있어서, 이 둘이 빠져 있는 것으로 보인다(이 조사의 추론). [S03][s03] [S11][s11] [S31][s31]

### 3-5. SAP 공식 샘플 저장소의 구성

SAP 공식 샘플 저장소 `SAP-samples/cloud-commerce-sample-setup`은 cx recipe와 Composable Storefront 기반의 2211 시나리오(`commerceSuiteVersion` 2211-jdk21.18)이다. 그 `localextensions.xml`에는 `commercewebservices`, `cmsocc`, `acceleratorocc`, `b2bocc`, `assistedservicewebservices`, `personalizationwebservices`, `spartacussampledata` 등이 들어 있다. `spartacussampledata`는 이 저장소의 Release에서 받는다. [S28][s28]

이 목록은 SAP가 정한 필수 목록이 아니라 **샘플 시나리오 하나의 구성**이다. 현행에서 쓰는 기능에 대응하는 것만 고르는 비교 기준으로 쓴다.

## 4. 엑스텐션별 명시 등록 판단

### 4-1. 기본 API·CMS·B2B·인증

아래의 현행 위치 번호는 제공된 `accelerator_extension_activated_list.txt`의 항목 번호이다.

| 엑스텐션 | 역할·필요 조건 | 현행 목록 | localextensions.xml 판단 | 근거 |
|---|---|---|---|---|
| `commercewebservices` | 상품·사용자·장바구니·주문 등 공통 커머스 기능의 OCC 서버 | `2-14-4`에 기재 | 기본 API 진입점으로 유지·확인. 직접 선언이 없다면 의존성 로딩 여부를 확인하고 명시 관리할 수 있다. 이미 선언돼 있으면 중복 추가하지 않는다. OCC의 main 엑스텐션이며 `/occ/v2/*`를 처리한다. | [S02][s02] [S08][s08] [S24][s24] [S25][s25] |
| `cmsocc` | CMS 페이지·컴포넌트를 Storefront 소비용 OCC로 조회 | 미기재 | 표준 CMS 기반 Storefront 사용 시 우선 추가 확인. 실제 미로딩이면 명시 추가한다. 수동 설치 시 XML에 추가한다는 공식 안내가 있다. | [S01][s01] [S03][s03] [S09][s09] |
| `b2bocc` | B2B 기능의 OCC 노출 | `2-5-3`에 기재 | B2B API 사용 시 유지·확인. Composable Storefront를 사용한다는 이유만으로 B2C 전용 사이트에까지 추가하는 것은 아니다. | [S02][s02] |
| `commercewebservicescommons` | Commerce Web Services 확장에 사용하는 공통 기능 | `2-14-5`에 기재 | 기존 구성을 유지한다. 하위 의존성으로 로드되는 경우 추가 명시가 일률 필수는 아니다. | [S02][s02] [S04][s04] [S05][s05] |
| `b2bwebservicescommons` | B2B Web Services 공통 DTO·리소스 | `2-5-5`에 기재 | 기존 B2B 구성을 유지한다. 직접·간접 의존성은 해당 업데이트 배포본의 `extensioninfo.xml`로 확인한다. | [S02][s02] [S05][s05] |
| `webservicescommons` | Web Services 공통 지원 | `2-37-3`에 `webservicescomons`로 기재 | 목록의 철자가 표준 이름과 다르므로 실제 이름·로딩을 확인한다. 문서상의 오기를 실제 설정 오류로 단정하지 않는다. 하위 의존성 여부를 확인한다. | [S02][s02] [S05][s05] |
| `authorizationserver` | OAuth 인증 서버 | Platform 목록에 기재 | 기본 구성·현행 로딩 확인 대상. 이미 로드되면 신규 명시 추가 불필요. | [S06][s06] [S07][s07] |
| `resourceserver` | 보호 API의 리소스 서버 인증 구성 | Platform 목록에 기재 | 위와 같음. | [S06][s06] |
| `oauth2commons` | 새 OAuth 구현의 공통 구성 | Platform 목록에 기재 | 위와 같음. JDK 21 환경에 구형 `oauth2`를 대신 추가하지 않는다. | [S06][s06] [S07][s07] |

### 4-2. cmswebservices가 이미 있어도 cmsocc를 조사해야 하는 이유

`cmsfacades`, `cmswebservices`, `cmsocc`는 별개의 엑스텐션이다. SAP WCMS 아키텍처는 `cmsocc`를 CMS 페이지·컴포넌트 조회용 OCC로, `cmsfacades`를 CMS 관련 로직으로, `cmswebservices`를 CMS 관련 REST 계층으로 설명한다. Composable Storefront는 CMS 콘텐츠를 백엔드에서 조회한다. [S01][s01] [S09][s09]

따라서 `2-36-4.cmsfacades`와 `2-36-5.cmswebservices`가 활성 목록에 있다는 사실만으로 **표준 Storefront용 CMS OCC API가 이미 활성화됐다고 판정할 수 없다.** `cmsocc`의 최종 로딩과 실제 `/cms/pages`, `/cms/components` 계열 API를 확인한다. 위 경로는 기본 OCC 경로와 사이트 식별자 뒤에 붙는 API 경로를 뜻한다. [S03][s03] [S32][s32]

- 4-2-1. 발췌([S03][s03] 본문 첫 문장): "The cmsocc extension provides endpoints for querying CMS page and component data using the OCC CMS REST API." 이 페이지에는 엔드포인트 경로 이름이 나오지 않는다(2026-12-18 확인).
- 4-2-2. 경로는 [S32][s32]에 나온다. 이 페이지는 `cmsocc`와 `cmsoccaddon`이 구현하는 API라고 설명하고, URI로 `https://{{host}}/occ/v2/{{storefront}}/users/{{userId}}/cms/pages?pagetype={{pageType}}&...`, `.../users/{{userId}}/cms/components/{{componentId}}`, `.../users/{{userId}}/cms/components`(POST)를 든다. 사용 예에는 `users/{userId}`가 없는 `/occ/v2/electronics/cms/pages?pageType=...`, `/occ/v2/electronics/cms/components/...`도 있다(2026-12-18 확인).
- 4-2-3. [S32][s32]는 위 `users/{{userId}}` 형식의 세 URI마다 기본으로 비활성이며 `commercewebservices.api.restrictions.disabled.endpoints`로 켠다고 적는다. 실제로 쓸 경로와 활성 여부는 7-2.에서 함께 확인한다.

### 4-3. 기능을 사용하는 경우 추가할 API

아래 항목은 모든 Composable Storefront의 공통 필수 목록이 아니다. 현행 업무 기능과 새 프런트엔드가 호출할 API를 대조해 선택한다.

| 기능·엑스텐션 | 현행 목록 | 추가 판단 | 근거 |
|---|---|---|---|
| Accelerator 관련 OCC: `acceleratorocc` | 미기재 | 사용하는 결제·체크아웃 API에 따라 추가한다. 예를 들어 공식 2211 API의 SOP 결제 및 merchant callback 설명은 `acceleratorocc`를 연결한다. 공식 문서는 SOP 결제(`.../payment/sop/request`, `/response`)를 쓰려면 이 엑스텐션이 필요하다고 명시하고, 공식 설치 가이드의 `sopmock` 설정(mock 결제로 체크아웃)도 이 API를 전제로 한다. 따라서 공식 가이드대로 개발 환경에서 체크아웃을 확인한다면 추가 대상이다. 모든 사이트의 공통 필수라고 단정하지 않는다. | [S11][s11] [S12][s12] [S22][s22] [S23][s23] |
| 상담원 대행구매 ASM: `assistedservicewebservices` | 미기재. `assistedservicefacades`, `assistedserviceservices`, `assistedservicestorefront`는 기재 | Composable Storefront에서 ASM을 사용하면 추가 대상이다. SAP가 Requirements에 해당 엑스텐션을 명시한다. 발췌(Requirements 절): "ASM in composable storefront requires the following SAP Commerce Cloud extensions: assistedservicewebservices extension". 기존 JSP용 `assistedservicestorefront`만으로 대체하지 않는다.<br>현행에서 ASM을 쓰는지는 공식 문서가 판정 방법을 제시하지 않는다(이 조사의 추론). `assistedservice*`가 활성 목록에 있는 것만으로 단정하지 않고, `assistedservicestorefront`가 storefront에 설치되어 `AssistedServiceFilter`가 필터 체인에 등록되어 있는지(확인 필요)와 업무상 실제 사용 여부를 확인한다. | [S10][s10] |
| 고객문의: `customerticketingocc` | 미기재. `ticketsystem`, 관련 Backoffice는 기재 | Composable Storefront Customer Service 기능을 사용하면 해당 엑스텐션과 의존성이 필요하다. 관리 화면 활성 여부와 고객용 API 활성 여부를 구분한다. | [S13][s13] |
| 개인화: 기존 `personalizationwebservices` 등 | `2-23`에 서비스·파사드·Web Services 기재 | 기존 구성을 기반으로 프런트엔드 개인화 연동과 추가 필요 구성을 조사한다. 현행에 이미 있으므로 새 Storefront 공통 필수 추가 목록으로 반복 기재하지 않는다. 공식 문서는 개인화 엑스텐션 설치를 요건으로 들고, `corsfilter.commercewebservices.*`에 `occ-personalization-id`, `occ-personalization-time` 헤더 추가를 요구한다. | 현행 목록, [S17][s17]의 기능별 API 확인 기준, [S29][s29] |
| SmartEdit(CMS 편집): `cmswebservices`, `previewwebservices`, `smartedit`, `cmssmartedit` 등 | 기재 | Storefront 표시 자체에는 필요 없고, 편집 기능을 쓸 때 필요하다. 공식 문서는 Composable Storefront에서 SmartEdit을 쓰는 전제로 2105 이상과 `spartacussampledata` 설치를 든다. 운영 환경에서 쓸 계획이면 샘플 데이터 대신 그에 해당하는 CMS 데이터(예: `CMSFlexComponent`, `/`로 시작하는 page label)를 프로젝트 쪽에서 준비해야 할 가능성이 있다. `1-2-3.`과 `1-2-6.`에서 이어서 확인한다. | [S26][s26] [S27][s27] |
| 프로젝트 고유 API: 예를 들어 `mocc` | 해당 이름은 미기재 | 표준 OCC가 제공하지 않는 현행 기능을 새 API로 구현하는 경우에만 프로젝트용 OCC 엑스텐션을 생성·등록한다. `mocc`는 제안 이름이며 현재 존재를 확인한 이름이 아니다. | [S14][s14] |

고객쿠폰, 상품구성, PunchOut 등 추가 기능이 이행 범위에 들어오면 해당 기능 문서의 백엔드 Requirements를 별도 확인한다. 이 문서의 조건부 목록은 전체 선택 기능에 대한 전수 목록이 아니다. [S17][s17]

현행은 B2B(`mb2baddon`, `b2bocc` 활성)다. Composable Storefront의 B2B 기능(조직 관리, 승인, 주문서 등)마다 추가 OCC 엑스텐션이 필요한지는 각 기능 페이지의 Requirements를 개별로 확인한다. SAP 공식 샘플의 `localextensions.xml`에는 `b2bpunchoutocc`, `savedorderformsocc`, `consignmenttrackingocc` 등이 있다. 현행에서 쓰는 기능에 대응하는 것만 고른다. [S28][s28]

## 5. localextensions.xml에 반영할 예시

### 5-1. 제공된 활성 목록을 전제로 한 우선 검토 차이

실제 설정과 최종 로딩 목록에서 `cmsocc`가 빠져 있다면, 기존 `<extensions>` 안에 다음 항목을 추가한다.

```xml
<extension name="cmsocc"/>
```

이는 **현재 목록에서 확인된 기본 CMS API 구성의 추가 후보**이며, 모든 기능의 이행 차이를 이 한 줄로 확정하는 것은 아니다. 수동 등록 방법은 [S03][s03], 2211의 역할·API 존재는 [S09][s09] [S15][s15]로 확인했다. 수동 설치 문구를 직접 확인한 개별 문서는 2205이므로, 최종 하위 의존성은 사용 중인 `2211-jdk21.x` 배포본에서 검증한다.

### 5-2. 기본 API 진입점을 명시 관리하는 병합 예시

아래는 **기존 localextensions.xml 전체를 대체하는 파일이 아니라 병합할 구성 예시**이다. 검색 경로는 먼저 두고, 기존 선언과 중복하지 않는다. 현재의 커스텀·업무·관리 엑스텐션은 별도로 유지·검토한다. [S04][s04]

```xml
<hybrisconfig>
    <extensions>
        <!-- 기존 검색 경로가 있으면 중복하지 않는다. -->
        <path dir="${HYBRIS_BIN_DIR}"/>

        <!-- 공통 커머스 OCC: 현행 목록상 이미 활성 -->
        <extension name="commercewebservices"/>

        <!-- 표준 Storefront 소비용 CMS OCC: 누락 여부 확인 후 추가 -->
        <extension name="cmsocc"/>

        <!-- B2B API를 사용하는 프로젝트에서 유지·확인 -->
        <extension name="b2bocc"/>

        <!-- 그 밖의 기존 엑스텐션 선언은 원래 구성을 유지·검토 -->
    </extensions>
</hybrisconfig>
```

`b2bocc`나 프로젝트 OCC 엑스텐션의 의존성으로 `commercewebservices`가 이미 로드된다면 기술적으로 직접 선언이 중복 의미를 가질 수 있다. 이 예시는 **운영할 API 진입점을 설정에서 명확히 보여 주려는 제안**이며, 모든 행이 SAP의 별도 직접 등록 의무라는 의미는 아니다. 실제 의존성은 배포본을 기준으로 판단한다. [S05][s05] [S08][s08]

OAuth 3개는 이 예시에 신규 추가 대상으로 넣지 않았다. **기본 로딩을 끈 구성 등에서 실제 미로딩으로 확인된 경우에만** 다음 선언으로 보완할 수 있다. 현행 목록상 이미 활성이라면 다시 추가하지 않는다. [S05][s05] [S06][s06]

```xml
<extension name="authorizationserver"/>
<extension name="resourceserver"/>
<extension name="oauth2commons"/>
```

### 5-3. 기능별 선택 선언

다음 예시는 해당 기능을 쓰기로 결정한 항목만 기존 `<extensions>` 안에 반영한다.

```xml
<!-- 해당 Accelerator 결제 API 사용 시 -->
<extension name="acceleratorocc"/>

<!-- Composable Storefront ASM 사용 시 -->
<extension name="assistedservicewebservices"/>

<!-- Composable Storefront Customer Service 사용 시 -->
<extension name="customerticketingocc"/>

<!-- 개발·검증 환경에서 샘플 사이트(-spa)를 쓰는 경우만. bin/custom에 별도 배치 -->
<extension name="spartacussampledata"/>
```

`commercewebservicescommons`, `webservicescommons` 같은 의존 엑스텐션은 `requires-extension`에 따라 자동으로 로드되므로 여기에 다시 나열하지 않는다(3-1. 참조). [S05][s05]

새 OCC 엑스텐션은 기존 AddOn을 JSP Storefront에 붙이는 방식과 구분한다. `cmsocc` 등을 도입하는 절차에 구형 `ant addoninstall`을 일률적으로 추가하지 않는다. SAP는 AddOn 기반 OCC v2 대신 extension 기반 구현을 권장한다. [S08][s08] [S18 (deprecated)][s18]

## 6. 일률적인 추가 대상으로 삼지 않는 항목

### 6-1. spartacussampledata

`spartacussampledata`는 Composable Storefront 참조 사이트용 샘플 데이터 변경·복제를 위한 엑스텐션이다. 기존 운영 사이트의 커머스 API와 CMS 데이터를 준비하는 방법을 이 샘플 엑스텐션 설치와 동일시하지 않는다.

SAP의 2205 Composable Storefront 설치 문서는 자체 데이터도 사용할 수 있다고 설명한다. 따라서 **기존 사이트를 이행하는 모든 프로젝트에서 `spartacussampledata`가 반드시 필요하다고 볼 수 없다.** 해당 문서의 샘플 스토어 필요 조건은 샘플 레시피 절차의 문맥이며 기존 사이트 전체에 대한 요구가 아니다. [S16][s16]

2211 Composable Storefront의 B2B Account Summaries 문서도 샘플 데이터 엑스텐션을 사용하지 않을 때 ImpEx로 구성하는 방법을 안내한다. 이는 해당 기능에 대한 구체적 예이며, 모든 기능의 데이터 변경이 같은 ImpEx로 해결된다는 의미는 아니다. [S20][s20]

한편 2211과 2211-jdk21의 공식 설치 가이드가 recipe에 추가하는 엑스텐션은 `spartacussampledata` 하나뿐이다(3-3. 참조). 이 엑스텐션은 `-spa` 샘플 사이트와 Composable Storefront용 콘텐츠 카탈로그를 만들고, `JspIncludeComponent`를 `CMSFlexComponent`로 바꾸며, page label을 `/`로 시작하도록 바꾼다. 표준 배포물에는 없고 SAP 샘플 저장소의 Release에서 따로 받아 `bin/custom`에 둔다. SmartEdit 연동의 전제 조건이기도 하다. 따라서 **개발·검증 환경에서 샘플 사이트로 동작을 확인할 때는 추가한다.** [S21][s21] [S22][s22] [S26][s26] [S27][s27] [S28][s28]

이 문서는 샘플 데이터 엑스텐션을 기본 명시 등록 목록에서 제외한다. 이 결정이 **CMS 데이터 변경도 필요 없다는 뜻은 아니다.** 어떤 CMS 타입·페이지·슬롯·컴포넌트와 사이트 데이터를 조정할지는 `1-2-3.`과 `1-2-6.`에서 별도로 조사한다.

2205 설치 문서는 샘플 데이터의 성격을 확인하는 보조 근거로 사용했다. 그 문서의 시스템 초기화 명령과 구형 OAuth ImpEx를 기존 DB 및 JDK 21 환경에 그대로 적용하는 절차를 제안하는 것은 아니다.

### 6-2. 구형 OCC·JSP UI·테스트용 엑스텐션

- `oauth2`: 대상 JDK 21 트랙에서는 새 OAuth 3개 엑스텐션으로 대체되었다. 구형 설치 예제를 따라 다시 추가하지 않는다. [S06][s06] [S07][s07]
- `ycommercewebservices`, `cmsoccaddon`, `acceleratorwebservicesaddon`, `b2boccaddon`: 새 구성은 `commercewebservices`와 extension 기반 OCC를 기준으로 조사한다. 구형 OCC AddOn을 신규 구성의 기본 선택으로 삼지 않는다. AddOn 기반 OCC는 2205부터 deprecated이고, Core OCC AddOn(`cmsoccaddon`, `acceleratorwebservicesaddon`, `b2boccaddon` 등)은 2027년 Q1, 템플릿(`ycommercewebservices` 등)은 2027년 Q3 업데이트에서 제거될 예정이다. 같은 기능은 `cmsocc`, `acceleratorocc`, `b2bocc` 같은 OCC 엑스텐션으로 쓴다. [S02][s02] [S18 (deprecated)][s18] [S19][s19] [S30][s30]
- `yocc`: 프로젝트 OCC를 생성하기 위한 템플릿이다. 프로젝트 API가 필요할 때 생성한 `*occ` 엑스텐션을 등록한다. 템플릿 자체를 모든 프로젝트의 운영 필수로 등록하는 것은 아니다. [S14][s14]
- `commercewebservicestests`, `b2bocctests`, 그 밖의 `*occtests`: 테스트 수행 구성과 일반 운영 기능 구성을 구분한다. 현행에 포함돼 있다는 이유만으로 이번 조사에서 제거하지는 않는다. [S02][s02]
- 기존 JSP용 AddOn·Backoffice·SmartEdit: 현행 기능과 편집·관리 도구의 사용 여부에 따라 유지·이행을 판단한다. 새 Storefront API의 명시 추가 목록과 별도로 관리한다. 현행 활성 목록의 deprecated AddOn(`assistedservicestorefront`, `commerceorgaddon`, `smarteditaddon` 등)은 JSP Storefront용이며, Composable Storefront에서는 OCC 엑스텐션과 Composable Storefront 라이브러리가 그 역할을 한다. 제거 여부는 `1-2-4.`(이행 대상 엑스텐션)와 함께 정리한다. 개별 대응은 6-3.에 정리했다.

### 6-3. deprecated JSP 엑스텐션과 Composable Storefront 기능의 대응표

mstorefront(JSP Storefront)를 mocc(OCC) 기반으로 이행할 때, mstorefront가 의존하는 다음 5개 엑스텐션은 Deprecation Status에서 같은 이유로 deprecated되어 있다. [S33][s33]

| Deprecated Component | Module | Announced deprecation with | Planned deletion |
|---|---|---|---|
| `acceleratorstorefrontcommons` | core-accelerator | 2205 | No date |
| `addonsupport` | core-accelerator | 2205 | No date |
| `assistedservicestorefront` | assisted-services | 2205 | No date |
| `commerceorgaddon` | b2b-accelerator | 2205 | No date |
| `selectivecartsplitlistaddon` | selective-cart | 2205 | No date |

#### 6-3-1. Mitigation plan에서 알 수 있는 것과 없는 것

- 5개 행의 Reason for deprecation과 Mitigation plan은 모두 같은 문구다. Mitigation plan은 더 현대적인 대안으로의 이전을 계획하라고 권하고, 다음 두 문서를 안내할 뿐이다. **대신할 엑스텐션의 이름은 적혀 있지 않다.** [S33][s33]
  - Changes to Planned Removal Date for Deprecated Accelerator UI and Extensions [S34][s34]: 2026년 6월부터 Accelerator UI 템플릿 엑스텐션에는 고정된 제거일이 없다(Planned deletion이 No date인 이유). 시작 방법으로 Composable Storefront의 Feature Compatibility Matrix에서 필요한 기능이 있는지 확인하고, 없는 기능은 SAP 담당자에게 전하라고 한다. Accelerator의 백엔드 기능 모듈은 deprecated가 아니라는 Note도 있다.
  - Deprecated AddOn-Based OCC V2 Extensions - Removal from SAP Commerce Cloud 2211 in 2027 [S30][s30]: AddOn 기반 OCC의 제거 일정이다. 위 5개 엑스텐션의 대체는 다루지 않는다.
- 따라서 SAP 문서에는 "엑스텐션 A → 엑스텐션 B" 형식의 1:1 대응표가 없다. **대응은 Composable Storefront의 기능 단위로, 각 기능 페이지의 Requirements가 요구하는 백엔드 엑스텐션으로 찾는다.** [S34][s34] [S35][s35]

#### 6-3-2. 대응표

Feature Compatibility Matrix의 기능 행([S35][s35])에서 각 기능 페이지로 들어가 Requirements를 확인했다(2026-12-18).

| 현행 엑스텐션 | 대응하는 Composable Storefront 기능 (Matrix의 CS 버전 / Commerce 버전) | 기능 페이지가 요구하는 백엔드 엑스텐션 | 판정 |
|---|---|---|---|
| `assistedservicestorefront` | Assisted Service Module (1.3 / 2105) | `assistedservicewebservices`. Requirements 목록에 이것 하나만 있다. [S10][s10] | **공식 근거 있음.** 4-3.의 ASM 행대로 `assistedservicewebservices`를 추가한다. |
| `commerceorgaddon` | B2B Commerce Organization (3.0 / 2105) | 페이지의 Prerequisites는 프런트엔드의 Organization feature library만 적고, 백엔드 엑스텐션 이름은 없다. [S37][s37] | **백엔드 미확정.** 현행에 이미 활성인 `b2bocc`([S02][s02])가 담당하는 것으로 보이지만, 이 페이지로는 확인되지 않는다. 조직 관리 API가 실제로 응답하는지 검증한다. |
| `selectivecartsplitlistaddon` | Selective Cart (1.5 / 2105) | Requirements: "The selectivecartaddon AddOn is also required." `selectivecartsplitlistaddon`은 언급이 없다. [S36][s36] | **대체 OCC 엑스텐션 없음.** Selective Cart 모듈은 `selectivecartaddon`, `selectivecartfacades`, `selectivecartservices`, `selectivecartsplitlistaddon`으로 구성되고, OCC 엑스텐션은 모듈에 없다. [S38][s38] split list 화면(분할 목록 표시)에 해당하는 Composable Storefront 기능은 Matrix에서 찾지 못했다. |
| `acceleratorstorefrontcommons` | 해당 기능 없음 | 없음 | **이행 후 불필요(추론).** JSP Storefront 공통 기반이므로, 화면이 Composable Storefront(Angular)로 바뀌면 역할이 없어진다. 백엔드 API는 `commercewebservices` 등 OCC가 맡는다. [S08][s08] |
| `addonsupport` | 해당 기능 없음 | 없음 | **이행 후 불필요(추론).** JSP Storefront에 AddOn을 설치하는 구조의 기반이다. OCC는 AddOn이 아닌 extension 기반 구조로 Web 컨텍스트에 통합된다. [S08][s08] |

- "추론"으로 표시한 행은 공식 문서에 대체 관계가 적혀 있지 않고, 엑스텐션의 역할과 OCC 구조에서 판단한 것이다.
- mocc가 이 엑스텐션들에 컴파일 의존(`requires-extension`)으로 걸려 있으면, 위 대응과 별도로 그 의존을 끊어야 이행이 끝난다. 의존 경로는 extension-dependency-tree-analyzer의 결과로 확인한다.

## 7. 엑스텐션 추가와 별도로 확인할 사항

이 절은 `1-2-1.`의 완료 조건과 후속 조사 항목을 구분하기 위한 것이다. 실제 적용·실행 결과는 아니다.

- 7-1. **최종 로딩 확인:** 실제 `localextensions.xml`의 검색 경로·자동 로딩 설정과 커스텀 `extensioninfo.xml`을 확인한다. `cmsocc` 미기재가 실제 미로딩인지 확정한다. 이번에는 SAP 설치본에 접근해 이 검증을 수행하지 않았다. [S04][s04] [S05][s05]
- 7-2. **API별 확인:** 기본 OCC의 상품·카트 API와 CMS 페이지·컴포넌트 API를 각각 확인한다. Swagger가 열리는 것만으로 모든 CMS·B2B·선택 기능 API의 준비를 입증하지 않는다. [S02][s02] [S09][s09]
- 7-3. **B2B 경로 설정:** `occ.rewrite.overlapping.paths.enabled`와 새 프런트엔드의 endpoint 설정을 맞춘다. 경로 충돌을 피하기 위한 설정이며 무조건 특정 값으로 변경하는 처방은 아니다. [S19][s19]
- 7-4. **JDK 21 OAuth 호환:** 새 구현의 JWT 및 지원 flow에 맞춰 클라이언트를 구성한다. 구형 password·implicit flow 예제를 그대로 사용하지 않는다. 엑스텐션 존재와 OAuth 클라이언트·프런트엔드 로그인 동작은 별도 확인 사항이다. [S06][s06] [S07][s07]
- 7-5. **CORS:** 브라우저가 호출하는 OCC·ASM 등 각 API의 허용 origin·method·header 구성을 확인한다. ASM 문서는 `assistedservicewebservices`의 별도 CORS 설정도 안내한다. 발췌(Configuring CORS 절): "The assistedservicewebservices extension requires CORS configuration." [S10][s10] 설정 키는 요청을 처리하는 백엔드 엑스텐션마다 다르다. `/occ/v2/*`는 `commercewebservices`이므로 `corsfilter.commercewebservices.*`, `/assistedservicewebservices/*`는 `corsfilter.assistedservicewebservices.*`이다. 발췌(Resolving the CORS Error 절): "To know which extension serves which URL, you can use the following table" 다음 표에 이 대응이 있다(2026-12-18 확인). 개인화를 쓰면 `corsfilter.commercewebservices.*`에 개인화 헤더도 추가한다. [S25][s25] [S29][s29]
- 7-6. **데이터와 업무 로직:** 기존 CMS 콘텐츠가 새 프런트엔드의 컴포넌트와 맞는지, 기존 서비스·파사드의 커스텀 로직이 OCC 호출에서도 실행되는지 조사한다. 엑스텐션 활성만으로 확인되는 사항이 아니다.
- 7-7. **빌드·DB·CCv2:** 빌드는 `1-2-2.`, 데이터 변경은 `1-2-3.`, CCv2의 manifest 및 webapp 노출은 후속 항목에서 다룬다. 이 문서는 실제 빌드·DB 업데이트·배포 명령을 실행하지 않았다. CCv2에서는 같은 엑스텐션을 `manifest.json`의 `extensions`(또는 `useConfig.extensions`로 참조하는 `localextensions.xml`)에 넣는다. `cmsocc` 문서는 수동 설치 시 `localextensions.xml` **또는 `manifest.json`**에 추가하라고 한다. [S03][s03]
- 7-8. **설치본 recipe와의 실제 대조:** SAP 문서의 recipe 페이지는 모듈 단위로만 적혀 있다. 정확한 엑스텐션 목록은 설치 zip의 `installer/recipes/cx_features_enabled/build.gradle`(그리고 그것이 상속하는 recipe)의 `extName` 목록이다. 이 목록을 현행 `localextensions.xml`과 비교하면 Composable Storefront 관련 누락을 빠짐없이 확인할 수 있다. 이 저장소의 `javaTool/extension-analyzer`로 두 구성을 각각 분석해 `extensions.csv`를 비교하는 방법도 있다. [S31][s31]

## 8. 1-2-1.에 적용할 정리 문안

> 2211-jdk21의 기존 활성 목록을 기준으로 commercewebservices와 B2B 사용 시 b2bocc의 로딩을 유지·확인한다. 표준 CMS 기반 Composable Storefront를 위해 cmsocc의 최종 로딩을 확인하고, 미로딩이면 localextensions.xml에 명시 추가한다. authorizationserver/resourceserver/oauth2commons는 기본 구성 및 현행 활성 여부를 확인하며 일률적인 신규 추가 대상으로 삼지 않는다. acceleratorocc, assistedservicewebservices, customerticketingocc 등은 사용하는 기능에 따라 추가한다. 하위 의존성은 검색 경로와 extensioninfo.xml의 자동 로딩을 확인하고 중복 나열하지 않는다. spartacussampledata는 기존 사이트 이행의 공통 필수로 삼지 않고, 개발·검증 환경에서 샘플 사이트를 쓰는 경우에만 추가한다.

위 문안은 본 조사에 따른 적용 제안이며 SAP의 단일 설치 목록을 인용한 문장이 아니다. 근거와 조건은 앞 절을 따른다.

## 9. 커스텀 OCC를 만드는 방법 (학습 메모)

- 추가일: 2026-12-10
- 출처: SAP Learning의 영상 **「カスタムOCC Webサービスの開発」**(커스텀 OCC Web 서비스 개발)에서 배운 내용
- 관련: [SAP Learning 코스 링크 정리](../sap_learning/mastering-technical-essentials-commerce-cloud.md)

### 9-1. 배운 내용

표준 OCC가 제공하지 않는 API(4-3.의 `mocc` 같은 프로젝트 고유 API)는 **커스텀 OCC 엑스텐션**으로 만든다.

- **`extgen` 명령어를 실행하고 템플릿으로 `yocc` 엑스텐션을 지정하면 커스텀 OCC 엑스텐션의 기본 틀이 만들어진다.**
- `yocc`는 프로젝트 OCC를 만들기 위한 **템플릿**이다. 템플릿 자체를 등록하는 것이 아니라, 생성된 `*occ` 엑스텐션을 `localextensions.xml`에 등록한다(6-2. 참조). [S14][s14]

명령 예시는 다음과 같다. 영상 내용과 일반적인 `extgen` 사용법을 바탕으로 정리한 것으로, **실제 환경에서는 아직 실행해 보지 않았다.**

```powershell
cd <hybris>\bin\platform
.\setantenv.bat
ant extgen -Dinput.template=yocc -Dinput.name=mocc -Dinput.package=com.example.mocc
```

- `-D…` 인자를 생략하면 템플릿, 엑스텐션 이름, 패키지를 대화식으로 묻는다.
- SAP 문서는 `yocc`로 만든 엑스텐션의 이름이 `occ`로 끝나야 하고 `commercewebservices`에 의존한다고 설명한다(위 예의 `mocc`). [S14][s14]

### 9-2. 앞으로 더 알아봐야 할 것

아직 기본 틀을 만드는 방법까지만 확인했다. 아래 항목은 **추가 조사가 필요하다.**

- 9-2-1. `yocc`로 생성된 엑스텐션의 폴더·파일 구성과 각 파일의 역할
- 9-2-2. 생성한 엑스텐션의 `localextensions.xml` 등록과 빌드·기동 확인 방법
- 9-2-3. 새 API(엔드포인트) 추가 방법: Controller, WsDTO, DTO 매핑, Facade 호출
- 9-2-4. 생성된 API의 URL 경로와 기존 OCC(`commercewebservices`) Web 컨텍스트와의 통합 방식 [S08][s08]
- 9-2-5. 인증·권한(JDK 21의 새 OAuth 구현)과 CORS 설정 [S06][s06]
- 9-2-6. Swagger 등 API 문서 노출과 테스트 방법
- 9-2-7. Composable Storefront(Angular)에서 커스텀 API를 호출하는 방법
- 9-2-8. 현행 Accelerator 기능 중 커스텀 OCC로 만들어야 할 기능의 선별

## 10. SAP 공식 근거 URL과 적용 범위

[S28][s28](SAP 공식 샘플 저장소, GitHub)를 빼면 모든 출처는 SAP Help Portal이다. 공식 문서로 근거를 확보한 항목에 대해 Q&A·블로그를 필수로 추가하지는 않았다. 개별 문서의 버전·적용 범위를 아래에 구분한다. 문서에 표시되는 라이브러리·패치 버전은 이후 갱신될 수 있으므로 실제 적용할 업데이트 릴리스와 대조한다.

| ID | 문서 | 버전·적용 범위 및 확인 내용 |
|---|---|---|
| [S01][s01] | About Composable Storefront | Composable Storefront 공식 소개. Commerce REST API를 통한 통신과 CMS 콘텐츠 사용. |
| [S02][s02] | Extensions and AddOns | Commerce 2211 전체 일람. commercewebservices·B2B OCC·공통 엑스텐션·테스트·구형 AddOn의 역할 확인. |
| [S03][s03] | cmsocc Extension | 개별 페이지는 Commerce 2205. CMS OCC 역할과 수동 설치 시 localextensions.xml 등록을 직접 명시. 2211은 S09·S15와 교차 확인. 발췌(이 URL의 페이지, 2026-12-18 확인): "The cmsocc extension provides endpoints for querying CMS page and component data using the OCC CMS REST API.", "To manually install the cmsocc extension, add it to your localextensions.xml file." 병합한 조사에서는 같은 페이지의 v2211판(<https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/b5a3f3e726424689867ecbbd7de22230.html?version=v2211>)을 참조했다: `cmsoccaddon`의 엑스텐션 버전, WCMS Module 소속, 수동 설치 시 `localextensions.xml` 또는 `manifest.json`에 추가. 발췌(v2211판): "To manually install the cmsocc extension, add it to your localextensions.xml or manifest.json file." 두 판 모두 엔드포인트 경로 이름은 나오지 않고, 관련 정보로 CMS OCC REST API Overview([S32][s32])를 링크함(2026-12-18 확인). |
| [S04][s04] | Configuration Options in localextensions.xml | Commerce 2205 구성 문서. 검색 경로, 경로 자동 로딩, 명시 등록과 의존성 로딩 규칙. |
| [S05][s05] | Extension Dependencies | Commerce Cloud 2211. requires-extension 및 Platform 기본 의존성 처리. |
| [S06][s06] | Moving to the New OAuth Implementation | Commerce Cloud 2211 업데이트 가이드. OAuth 대체 3종, 기본 구성 포함, JWT 및 지원 인증 흐름. |
| [S07][s07] | OAuth Replacement | Commerce Cloud 2211 JDK 21 업데이트의 OAuth 교체와 password·implicit flow 미지원. |
| [S08][s08] | OCC Extension-Based Architecture | Commerce Cloud 2211. commercewebservices와 OCC 확장의 의존·Web 컨텍스트 통합 구조. |
| [S09][s09] | WCMS Module Architecture | Commerce Cloud 2211. cmsocc·cmsfacades·cmswebservices의 역할 구분. |
| [S10][s10] | Assisted Service Module | Composable Storefront 2211 가이드. ASM의 assistedservicewebservices 요구, JDK 21 인증 및 CORS, 상담원 그룹 `asagentgroup`의 OCC CMS 데이터 읽기 권한.<br>발췌(Granting CMS Permissions 절): "The asagentgroup user group needs specific rights to read CMS data from OCC." 1905.5 이상에서 새로 초기화하면 권한이 이미 있고, 그보다 오래된 버전에서 업그레이드했으면 ImpEx로 권한을 넣는다. CMS endpoint 이름은 이 페이지에 나오지 않음.<br>발췌(Requirements 절): "ASM in composable storefront requires the following SAP Commerce Cloud extensions:" 다음 목록에 "assistedservicewebservices extension" 하나만 있음. 발췌(Configuring CORS 절): "The assistedservicewebservices extension requires CORS configuration." `assistedservicefacades`, `assistedservicestorefront`와 현행 ASM 사용 여부의 판정 방법은 이 페이지에 나오지 않음(2026-12-18 확인) |
| [S11][s11] | acceleratorocc Extension | Accelerator 2211. Core Accelerator 기능의 OCC 노출 역할. `acceleratorfacades`, `acceleratorservices`에 의존하고 `acceleratorservices`가 Payment Gateway Mock을 제공. Core Accelerator Module 소속. |
| [S12][s12] | Commerce Webservices API | Commerce 2211 API. SOP 결제·merchant callback 설명과 acceleratorocc의 연결. 인증 예제를 JDK 21 OAuth 구성 근거로 사용하지 않음. |
| [S13][s13] | Customer Service | Composable Storefront 2211 가이드. Customer Service 사용 시 customerticketingocc 및 의존성 필요. |
| [S14][s14] | yocc Extension | 개별 페이지는 Commerce 2205. 프로젝트용 OCC 템플릿, 이름의 occ 접미사와 commercewebservices 의존성. |
| [S15][s15] | API Documentation for 2211-jdk21 Updates | JDK 21 트랙에서도 cmsocc와 cmswebservices가 별도 API로 제공되는지 확인. 최신·preview 열을 실제 적용 버전으로 혼동하지 않음. |
| [S16][s16] | Installing SAP Commerce Cloud 2205 for use with Composable Storefront | 본문 대상은 Commerce 2205. 샘플 레시피·spartacussampledata의 성격과 자체 데이터 사용 가능성만 보조 근거로 사용. |
| [S17][s17] | Complementary Products, Product Packs, and Services | Commerce Cloud 2211. Composable Storefront 버전 호환성과 기능별 API 제공 버전을 확인할 필요. |
| [S18 (deprecated)][s18] | Omni Commerce Connect | Commerce Cloud 2211. AddOn 기반 OCC v2의 deprecated 상태와 extension 기반 구현 권장. |
| [S19][s19] | Common Pitfalls in Transition to New OCC Extensions | Commerce Cloud 2211. B2B 경로 충돌과 occ.rewrite.overlapping.paths.enabled 등 이행 시 주의점. |
| [S20][s20] | B2B Account Summaries | Composable Storefront 2211 가이드. 해당 기능에서 spartacussampledata 미사용 시 ImpEx로 구성하는 대안. |
| [S21][s21] | Installing SAP Commerce Cloud 2211 for use with Composable Storefront | Composable Storefront 가이드. `cx`를 복사해 `cx-for-spa`를 만들고 `spartacussampledata` 주석 해제. OCC 클라이언트 ImpEx. `commercewebservices`처럼 OCC를 지원하는 엑스텐션을 포함하면 자체 샘플 데이터를 써도 된다는 설명. |
| [S22][s22] | Installing SAP Commerce Cloud 2211-jdk21 for use with Composable Storefront | Composable Storefront 가이드. `cx_features_enabled`를 복사해 `cx_features_enabled_for_spa`를 만듦. `loginpageuri.allowed.hosts`, `SameSite`, `sopmock` 설정. public OAuth 클라이언트. 샘플 custom.properties의 `occ.rewrite.overlapping.paths.enabled`, `corsfilter*` 설명. |
| [S23][s23] | Payment in OCC | Commerce Cloud 2211. SOP 결제에는 `acceleratorocc`가 필요. |
| [S24][s24] | OCC API Implementation | Commerce Cloud 2211. `commercewebservices`는 OCC의 main 엑스텐션. Commercewebservicescep 모듈은 `commercewebservices`, `commercewebservicestests`, `acceleratorocc`로 구성. |
| [S25][s25] | Cross-Origin Resource Sharing (CORS) | Composable Storefront 2211 가이드. URL과 백엔드 엑스텐션의 대응: `/occ/v2/*` → `commercewebservices`, `/assistedservicewebservices/*` → `assistedservicewebservices`.<br>발췌(Resolving the CORS Error 절): "To know which extension serves which URL, you can use the following table" 다음 표(Webservice URL / Back End Extension Name)에 `/assistedservicewebservices/*` → `assistedservicewebservices` 행이 있음(2026-12-18 확인) |
| [S26][s26] | Spartacus Sample Data Extension | Composable Storefront 2211 가이드. `-spa` 사이트와 콘텐츠 카탈로그 생성. `JspIncludeComponent`를 `CMSFlexComponent`로 교체. page label을 `/`로 시작하도록 변경 등. |
| [S27][s27] | SmartEdit Integration | Composable Storefront 2211 가이드. Prerequisites: 2105 이상과 `spartacussampledata` 설치. |
| [S28][s28] | SAP-samples/cloud-commerce-sample-setup (GitHub) | SAP 공식 샘플 저장소. README: CX recipe와 Composable Storefront 기반의 2211 시나리오(`commerceSuiteVersion` 2211-jdk21.18). `localextensions.xml`에 `commercewebservices`, `cmsocc`, `acceleratorocc`, `b2bocc`, `assistedservicewebservices`, `personalizationwebservices`, `spartacussampledata` 등이 포함됨. Release에서 `spartacussampledata`를 받음. |
| [S29][s29] | Personalization Integration | Composable Storefront 2211 가이드. 개인화 엑스텐션 설치가 요건. `corsfilter.commercewebservices.*`에 `occ-personalization-id`, `occ-personalization-time` 추가. |
| [S30][s30] | Deprecated AddOn-Based OCC V2 Extensions - Removal from SAP Commerce Cloud 2211 in 2027 | Commerce Cloud 2211. AddOn 기반 OCC는 2205부터 deprecated. Core OCC AddOn은 2027년 Q1, 템플릿(`ycommercewebservices` 등)은 2027년 Q3 업데이트에서 제거 예정. |
| [S31][s31] | Installer Recipes | Commerce Cloud 2211. recipe별 포함 모듈. `cx_features_enabled`는 `cx`와 같은 모듈에 feature toggle을 켠 것(2211.4에서 추가). `cx_old_occ`는 OCC 엑스텐션 대신 AddOn 버전 OCC를 씀. |
| [S32][s32] | CMS OCC REST API Overview | Commerce Cloud 2211. `cmsocc`와 `cmsoccaddon`이 구현하는 WCMS OCC REST API의 URI와 사용 예.<br>발췌(Getting CMS Page Data by Page Type 절): URI "https://{{host}}/occ/v2/{{storefront}}/users/{{userId}}/cms/pages?pagetype={{pageType}}&{{pageLabelOrId\|\|code}}", Note "This API is disabled by default." 컴포넌트 단건 GET(`.../cms/components/{{componentId}}`)과 복수 POST(`.../cms/components`)도 같은 형식(2026-12-18 확인) |
| [S33][s33] | Deprecation Status | Commerce Cloud 2211. `acceleratorstorefrontcommons`, `addonsupport`(core-accelerator), `assistedservicestorefront`(assisted-services), `commerceorgaddon`(b2b-accelerator), `selectivecartsplitlistaddon`(selective-cart)은 모두 2205에 deprecated, Planned deletion은 No date.<br>발췌(5개 행 공통 Reason for deprecation): "The deprecation of the Accelerator UI and older OCC template extensions is aligned with the SAP Commerce Cloud vision to provide a modern and headless commerce experience." Mitigation plan은 이전 계획을 권하고 [S34][s34]와 [S30][s30]를 안내함. 대체 엑스텐션 이름은 없음(2026-12-18 확인) |
| [S34][s34] | Changes to Planned Removal Date for Deprecated Accelerator UI and Extensions | Commerce Cloud 2211 Accelerators. 2026년 6월 갱신: Accelerator UI 템플릿 엑스텐션은 향후 업데이트 릴리스에서 제거하지 않으며 고정 제거일이 없음. Accelerator 백엔드 기능 모듈은 deprecated가 아님. 시작 방법: Feature Compatibility Matrix([S35][s35])로 필요한 기능을 확인하고, 없는 기능은 담당자에게 전달. 엑스텐션별 대체표는 없음(2026-12-18 확인) |
| [S35][s35] | Feature Compatibility Matrix | Composable Storefront 2211 가이드. 기능별 Composable Storefront 버전과 필요한 Commerce 버전. Assisted Service Module 1.3 / 2105, B2B Commerce Organization 3.0 / 2105, Selective Cart 1.5 / 2105. 백엔드 엑스텐션은 각 기능 페이지에 있음(2026-12-18 확인) |
| [S36][s36] | Selective Cart | Composable Storefront 2211 가이드. 발췌(Requirements 절): "The Selective Cart feature requires release 1905.11 of SAP Commerce Cloud.", "The selectivecartaddon AddOn is also required." `selectivecartsplitlistaddon`은 언급 없음(2026-12-18 확인) |
| [S37][s37] | B2B Commerce Organization | Composable Storefront 2211 가이드. Prerequisites는 Organization feature library만 적음. 백엔드 엑스텐션 이름은 없음(2026-12-18 확인) |
| [S38][s38] | Selective Cart Architecture | Commerce Cloud 2211 Accelerators. Selective Cart 모듈은 `selectivecartaddon`, `selectivecartfacades`, `selectivecartservices`, `selectivecartsplitlistaddon`으로 구성. `selectivecartsplitlistaddon`은 장바구니 페이지에서 split list 표시 UI를 제공하는 storefront controller(2026-12-18 확인) |

### 출처 URL

- S01: <https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/c9dcbd1ca0ec4219ac3c51b29c44625e.html>
- S02: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/8bc0c14886691014a0d4f274a720596f.html>
- S03: <https://help.sap.com/docs/PRODUCT_ID/9d346683b0084da2938be8a285c0c27a/b5a3f3e726424689867ecbbd7de22230.html>
- S04: <https://help.sap.com/docs/SAP_COMMERCE/b490bb4e85bc42a7aa09d513d0bcb18e/cce26d8ef435425fb9e054d91794148c.html>
- S05: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/20125f0eca6340dba918bda360e3cdfa/8bbf3a9d86691014aa4189bf3ac0eb88.html>
- S06: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/75d4c3895cb346008545900bffe851ce/d079f886cab647e5a0555e2cae8e4416.html>
- S07: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/251a1313585a498eb998c2f974f4f338/fb5dd1554b8247be98fe3cc728d09ea4.html>
- S08: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/d46d19516961438f8939718e87ed787b.html?locale=en-US>
- S09: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/4cf11877c72143419a948f06943c62d3.html>
- S10: <https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/eaef8c61b6d9477daf75bff9ac1b7eb4/8b02b85517af4804a6cc3743f54ead07.html>
- S11: <https://help.sap.com/docs/PRODUCT_ID/7e47d40a176d48ba914b50957d003804/bb335304972d47a2857b941741d3a3d3.html?locale=en-US&state=PRODUCTION&version=v2211>
- S12: <https://help.sap.com/doc/02b60a4c6e774a73aa55b15886d75016/2211/en-US/index.html>
- S13: <https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/7ecc65667bf34f19a2d4917fc18642f7.html>
- S14: <https://help.sap.com/docs/SAP_COMMERCE/9d346683b0084da2938be8a285c0c27a/9136088a207c4fc1bb5ec2b53c462b23.html>
- S15: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/89dcf2f41a1d4de98b439b4da0968603.html>
- S16: <https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/cfcf687ce2544bba9799aa6c8314ecd0/c71881990a354faa94172efdd9d2e7ca.html?locale=en-US>
- S17: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/24fc607154ce4317bdebf85dce87bf07.html>
- S18 (deprecated): <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8c19ab00866910148f87bf32d4a60d38.html?locale=en-US&q=occ>
- S19: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/106d919b1af34efe9e3744f841af11ec.html>
- S20: <https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/eaef8c61b6d9477daf75bff9ac1b7eb4/a8b666a8089b450c9a021e510230dab9.html>
- S21: <https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/cfcf687ce2544bba9799aa6c8314ecd0/6a04941777e242508bdd1dc395a15553.html>
- S22: <https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/cfcf687ce2544bba9799aa6c8314ecd0/928ce101922944e3b546cf39d9831a4d.html>
- S23: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8c261cad866910149bcad3d2c5be5f37.html?version=v2211>
- S24: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8b422f4b86691014b579bb20d6432cde.html?version=v2211>
- S25: <https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/cfcf687ce2544bba9799aa6c8314ecd0/fd2a6a98b4dc43c1873220e1deafc0f0.html?version=2211>
- S26: <https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/cfcf687ce2544bba9799aa6c8314ecd0/edc7f3a95ac4424b9cc5077d86a62e36.html?version=2211>
- S27: <https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/962112809f9a48f9b36aa05b208b3731/266db66bf8a7423193f30b5cacccd7ce.html?version=2211>
- S28: <https://github.com/SAP-samples/cloud-commerce-sample-setup> (`localextensions.xml`: <https://github.com/SAP-samples/cloud-commerce-sample-setup/blob/main/core-customize/hybris/config/localextensions.xml>, Release: <https://github.com/SAP-samples/cloud-commerce-sample-setup/releases>)
- S29: <https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/962112809f9a48f9b36aa05b208b3731/06a12afbc2fc4daaa9d5c9bbd8b02690.html?version=2211>
- S30: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/4a4f5d0d120340fc837106e68b894d74.html?version=v2211>
- S31: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/8be4e0379b294fbabf36d26e7ca4169d/93f848b153934721bfb3902e5cf6af3c.html?version=v2211>
- S32: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/fcc16347630a4b0da585fcfd46adfd50.html?version=v2211>
- S33: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/8bb15ed586691014a948d1553f4947cf.html?version=v2211>
- S34: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/1f1c6885781a4267a99c5d619d1f1edd.html?version=v2211>
- S35: <https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/7f4265e58242466aba453632401cdff4.html?version=2211>
- S36: <https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/c202453f2e7e4499930689dc65a1ecbd.html?version=2211>
- S37: <https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/7baec2c402ab439ebd36cf215b72bf3f.html?version=2211>
- S38: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/7e47d40a176d48ba914b50957d003804/923b6bd803734e168a6b2e7c1087caec.html?version=v2211>

[s01]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/c9dcbd1ca0ec4219ac3c51b29c44625e.html
[s02]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/8bc0c14886691014a0d4f274a720596f.html
[s03]: https://help.sap.com/docs/PRODUCT_ID/9d346683b0084da2938be8a285c0c27a/b5a3f3e726424689867ecbbd7de22230.html
[s04]: https://help.sap.com/docs/SAP_COMMERCE/b490bb4e85bc42a7aa09d513d0bcb18e/cce26d8ef435425fb9e054d91794148c.html
[s05]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/20125f0eca6340dba918bda360e3cdfa/8bbf3a9d86691014aa4189bf3ac0eb88.html
[s06]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/75d4c3895cb346008545900bffe851ce/d079f886cab647e5a0555e2cae8e4416.html
[s07]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/251a1313585a498eb998c2f974f4f338/fb5dd1554b8247be98fe3cc728d09ea4.html
[s08]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/d46d19516961438f8939718e87ed787b.html?locale=en-US
[s09]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/4cf11877c72143419a948f06943c62d3.html
[s10]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/eaef8c61b6d9477daf75bff9ac1b7eb4/8b02b85517af4804a6cc3743f54ead07.html
[s11]: https://help.sap.com/docs/PRODUCT_ID/7e47d40a176d48ba914b50957d003804/bb335304972d47a2857b941741d3a3d3.html?locale=en-US&state=PRODUCTION&version=v2211
[s12]: https://help.sap.com/doc/02b60a4c6e774a73aa55b15886d75016/2211/en-US/index.html
[s13]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/7ecc65667bf34f19a2d4917fc18642f7.html
[s14]: https://help.sap.com/docs/SAP_COMMERCE/9d346683b0084da2938be8a285c0c27a/9136088a207c4fc1bb5ec2b53c462b23.html
[s15]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/89dcf2f41a1d4de98b439b4da0968603.html
[s16]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/cfcf687ce2544bba9799aa6c8314ecd0/c71881990a354faa94172efdd9d2e7ca.html?locale=en-US
[s17]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/24fc607154ce4317bdebf85dce87bf07.html
[s18]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8c19ab00866910148f87bf32d4a60d38.html?locale=en-US&q=occ
[s19]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/106d919b1af34efe9e3744f841af11ec.html
[s20]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/eaef8c61b6d9477daf75bff9ac1b7eb4/a8b666a8089b450c9a021e510230dab9.html
[s21]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/cfcf687ce2544bba9799aa6c8314ecd0/6a04941777e242508bdd1dc395a15553.html
[s22]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/cfcf687ce2544bba9799aa6c8314ecd0/928ce101922944e3b546cf39d9831a4d.html
[s23]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8c261cad866910149bcad3d2c5be5f37.html?version=v2211
[s24]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8b422f4b86691014b579bb20d6432cde.html?version=v2211
[s25]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/cfcf687ce2544bba9799aa6c8314ecd0/fd2a6a98b4dc43c1873220e1deafc0f0.html?version=2211
[s26]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/cfcf687ce2544bba9799aa6c8314ecd0/edc7f3a95ac4424b9cc5077d86a62e36.html?version=2211
[s27]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/962112809f9a48f9b36aa05b208b3731/266db66bf8a7423193f30b5cacccd7ce.html?version=2211
[s28]: https://github.com/SAP-samples/cloud-commerce-sample-setup
[s29]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/962112809f9a48f9b36aa05b208b3731/06a12afbc2fc4daaa9d5c9bbd8b02690.html?version=2211
[s30]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/4a4f5d0d120340fc837106e68b894d74.html?version=v2211
[s31]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/8be4e0379b294fbabf36d26e7ca4169d/93f848b153934721bfb3902e5cf6af3c.html?version=v2211
[s32]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/fcc16347630a4b0da585fcfd46adfd50.html?version=v2211
[s33]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/8bb15ed586691014a948d1553f4947cf.html?version=v2211
[s34]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/1f1c6885781a4267a99c5d619d1f1edd.html?version=v2211
[s35]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/7f4265e58242466aba453632401cdff4.html?version=2211
[s36]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/c202453f2e7e4499930689dc65a1ecbd.html?version=2211
[s37]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/7baec2c402ab439ebd36cf215b72bf3f.html?version=2211
[s38]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/7e47d40a176d48ba914b50957d003804/923b6bd803734e168a6b2e7c1087caec.html?version=v2211

관련 문서(이 저장소): [../../sap-commerce-2211-accelerator-occ-extensions.md](../../sap-commerce-2211-accelerator-occ-extensions.md) (Accelerator에서 OCC를 쓰기 위한 엑스텐션 구성)
