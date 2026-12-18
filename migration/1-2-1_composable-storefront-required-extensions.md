# [1-2-1] composable storefront 사용을 위해 localextensions.xml에 명시할 extension 조사

- 대상 항목: `migration_content.txt`의 **1-2-1**(composable storefront에서 사용하는 extension을 localextensions.xml에 명시적으로 추가한다)
- 전제: 온프레미스(`localextensions.xml`) 기준. SAP Commerce Cloud **2211-jdk21**. 현행 활성 목록은 [accelerator_extension_activated_list.txt](accelerator_extension_activated_list.txt)
- 조사일: 2026-12-01. SAP Help Portal 문서는 이날 열람한 내용 기준이다.

## 1. 결론

SAP는 "composable storefront에 필요한 최소 extension 목록"을 따로 내놓지 않는다. 공식 설치 가이드는 **표준 recipe(2211-jdk21은 `cx_features_enabled`, 2211(JDK17)은 `cx`)에 `spartacussampledata`만 추가**하는 방식이다([(*1)](#ref1), [(*2)](#ref2)). 그래서 필요한 extension은 아래 두 가지를 합쳐 판단했다.

- 공식 가이드와 extension 문서가 composable storefront 또는 OCC에 필요하다고 명시한 extension
- SAP 공식 샘플 저장소(cx recipe 기반, 2211-jdk21.18)의 `localextensions.xml`([(*10)](#ref10))

현행 활성 목록과 대조한 결과는 아래와 같다.

| 구분 | extension | 현행 | 판단 | 근거 |
|---|---|---|---|---|
| **추가 필요** | `cmsocc` | 없음 | composable storefront는 CMS 페이지/컴포넌트를 OCC CMS API(`/occ/v2/{site}/cms/...`)로 받는다. 이 API를 제공하는 extension이다. 공식 문서는 수동 설치 시 `localextensions.xml` 또는 `manifest.json`에 추가하라고 한다. | [(*3)](#ref3) |
| **추가 필요** | `acceleratorocc` | 없음 | SOP 결제 OCC API(`.../payment/sop/request`, `/response`)를 제공한다. 공식 문서는 SOP 결제를 쓰려면 이 extension이 필요하다고 명시한다. 공식 설치 가이드의 `sopmock` 설정(mock 결제로 체크아웃)도 이 API를 전제로 한다. | [(*4)](#ref4), [(*5)](#ref5), [(*2)](#ref2) |
| 기능 사용 시 추가 | `assistedservicewebservices` | 없음 | **공식 문서의 근거**: ASM(고객 대행 기능)을 composable storefront에서 쓸 때 필요하다고 Requirements에 명시되어 있다. 발췌([(*6)](#ref6) Requirements): "ASM in composable storefront requires the following SAP Commerce Cloud extensions: assistedservicewebservices extension". 또 `/assistedservicewebservices/*` URL을 이 extension이 처리한다([(*7)](#ref7)).<br>**이 조사의 추론(공식 문서에 근거 없음)**: 현행에서 ASM을 쓰는지는 공식 문서가 판정 방법을 제시하지 않는다. 현행 활성 목록에 `assistedservicefacades`, `assistedservicestorefront`가 있다는 것만으로는 사용 중이라고 단정할 수 없다. JSP storefront용 addon인 `assistedservicestorefront`가 storefront에 설치되어 `AssistedServiceFilter`가 필터 체인에 등록되어 있는지(확인 필요), 업무에서 ASM을 실제로 쓰는지를 확인한 뒤 추가 여부를 정한다. | [(*6)](#ref6), [(*7)](#ref7) |
| 개발/검증 환경에서 추가 | `spartacussampledata` | 없음 | 공식 설치 가이드가 recipe에 추가하는 유일한 extension이다. `-spa` 샘플 사이트와 composable storefront용 콘텐츠 카탈로그를 만든다. 표준 배포물에는 없고 SAP 샘플 저장소 Release에서 따로 받아 `bin/custom`에 둔다. SmartEdit 연동의 전제 조건이기도 하다. | [(*1)](#ref1), [(*2)](#ref2), [(*8)](#ref8), [(*9)](#ref9) |
| 이미 활성 (유지) | `commercewebservices` | 활성 | OCC REST API 본체(`/occ/v2/*`)다. composable storefront가 호출하는 기본 백엔드다. | [(*5)](#ref5), [(*7)](#ref7), [(*2)](#ref2) |
| 이미 활성 (유지) | `authorizationserver`, `resourceserver`, `oauth2commons` | 활성 | 2211-jdk21의 OAuth 서버/리소스 서버다. composable storefront 로그인(Authorization Code Flow)과 OCC 인증에 쓰인다. 2211-jdk21 가이드의 OAuth 클라이언트 ImpEx와 `/authorizationserver/oauth/authorize` 확인 절차가 이것을 전제로 한다. | [(*2)](#ref2) |
| 이미 활성 (유지) | `b2bocc` | 활성 | B2B OCC API다. B2B storefront를 쓸 경우 필요하다. B2C와 병행할 때는 `occ.rewrite.overlapping.paths.enabled`(공식 샘플 custom.properties 항목)를 확인한다. | [(*2)](#ref2), [(*10)](#ref10) |
| 이미 활성 (유지) | `personalizationwebservices` | 활성 | 개인화 기능을 쓸 때 필요하다. 공식 문서는 개인화 extension 설치를 요건으로 들고 CORS 헤더 추가를 요구한다. | [(*11)](#ref11) |
| 이미 활성 (유지) | `cmswebservices`, `previewwebservices`, `smartedit`, `cmssmartedit` 등 | 활성 | SmartEdit(CMS 편집) 계열이다. storefront 표시 자체에는 필요 없고, 편집 기능을 쓸 때 필요하다. | [(*9)](#ref9) |

`localextensions.xml`에 추가할 내용은 아래와 같다(현행 목록 기준의 차이만).

```xml
<!-- composable storefront: OCC CMS API -->
<extension name="cmsocc"/>
<!-- composable storefront: SOP 결제(체크아웃) OCC API -->
<extension name="acceleratorocc"/>
<!-- ASM을 composable storefront에서 쓰는 경우 -->
<extension name="assistedservicewebservices"/>
<!-- 개발/검증 환경에서 샘플 사이트(-spa)를 쓰는 경우만. bin/custom에 별도 배치 -->
<extension name="spartacussampledata"/>
```

- `commercewebservicescommons`, `webservicescommons` 같은 의존 extension은 `requires-extension`에 따라 자동으로 로드된다. 명시하지 않아도 된다.
- `ycommercewebservices` 템플릿과 AddOn 기반 OCC(`cmsoccaddon`, `acceleratorwebservicesaddon`, `b2boccaddon` 등)는 쓰지 않는다. 이들은 2205부터 deprecated다. Core OCC AddOn은 2027년 Q1 업데이트에서, 템플릿 extension은 2027년 Q3 업데이트에서 제거될 예정이다. 같은 기능은 `cmsocc`, `acceleratorocc`, `b2bocc` 같은 **OCC extension**으로 쓴다([(*12)](#ref12)).

## 2. 공식 설치 가이드가 말하는 방법

### 2211-jdk21 ([(*2)](#ref2))

1. `spartacussampledata`를 받아 `hybris/bin/custom`에 둔다. 그 안의 `custom.properties`를 `installer/customconfig`로 옮긴다.
2. `custom.properties`에 다음 설정을 추가한다.
   - `authserver.oauthclientdetails.loginpageuri.allowed.hosts=localhost`: composable storefront의 자체 로그인 페이지를 허용
   - `cookies.SameSite.enabled=true`
   - `acceleratorservices.payment.sopmock.enabled=true`: 개발/스테이징 전용. production에서는 실제 PSP를 연동
3. `installer/recipes/cx_features_enabled`를 복사해 `cx_features_enabled_for_spa`를 만든다. 그 `build.gradle`에서 주석 처리된 `extName 'spartacussampledata'`의 주석을 해제한다.
4. `install.bat -r cx_features_enabled_for_spa`로 설정을 만들고, `initialize`, `start` 순으로 실행한다.
5. OAuth 클라이언트를 ImpEx로 등록한다. 2211-jdk21은 `public=true`, `loginPageUri`를 가진 public client(`mobile_android_public`)이고, 2211(JDK17)의 `clientSecret` 방식과 다르다.

### 2211 (JDK17) ([(*1)](#ref1))

절차는 같다. recipe가 `cx`(복사본 `cx-for-spa`)이고, OAuth 클라이언트는 `client-side`, `mobile_android`(secret 방식)이다.

### recipe 구성 ([(*13)](#ref13))

- `cx_features_enabled`는 `cx`와 같은 모듈을 쓰고 feature toggle만 켠 recipe다(2211.4에서 추가).
- `cx`에는 모든 recipe 공통 모듈(Commerce Services, WCMS, Core Accelerator, Web Services Commons, Personalization, SmartEdit, OMS 등)이 들어간다. 여기에 B2B/B2C Accelerator, Assisted Service 등이 더해진다.
- `cx_old_occ` recipe는 OCC Extension 대신 AddOn 버전 OCC를 쓰는 변형이다. 즉 표준 `cx`는 **OCC extension 방식**이다.
- 앞의 `cmsocc`는 WCMS Module([(*3)](#ref3)), `acceleratorocc`는 Core Accelerator Module([(*4)](#ref4))에 속한다. 둘 다 공통 모듈이라 모든 recipe에 들어 있다. 현행 시스템은 recipe가 아니라 프로젝트의 `localextensions.xml`로 구성되어 있어서, 이 둘이 빠져 있는 것으로 보인다.

## 3. 현행 시스템 관점의 메모

- **1-1-2 전제와의 차이**: `migration_content.txt`의 1-1-2는 "composable storefront용 표준 extension은 비활성"이라고 적고 있다. 그런데 현행 활성 목록에는 `commercewebservices`(OCC 본체), OAuth 3종, `b2bocc`, `personalizationwebservices`가 이미 활성이다. 실제로 비활성인 것은 위 표의 "추가 필요"와 "기능 사용 시 추가" 항목이다. 1-1-2의 서술을 고칠지 검토가 필요하다.
- **SmartEdit**: composable storefront에서 SmartEdit을 쓰려면 `spartacussampledata`를 설치하라고 되어 있다([(*9)](#ref9)). 운영 환경에서 SmartEdit을 쓸 계획이면, 샘플 데이터 대신 그에 해당하는 CMS 데이터(예: `CMSFlexComponent`, `/`로 시작하는 page label)를 프로젝트 쪽에서 준비해야 할 가능성이 있다([(*8)](#ref8)). 이 부분은 1-2-3(DB 이행)과 1-2-6(페이지-슬롯-컴포넌트 이행)에서 이어서 확인한다.
- **CORS**: composable storefront가 다른 origin에서 OCC를 호출하므로 `corsfilter.commercewebservices.*`(ASM을 쓰면 `corsfilter.assistedservicewebservices.*`도) 설정이 필요하다([(*7)](#ref7)). extension 추가와 함께 반영할 항목이다.
- **manifest.json(CCv2)**: `cmsocc` 공식 문서는 수동 설치 시 `localextensions.xml` **또는 `manifest.json`**에 추가하라고 한다([(*3)](#ref3)). CCv2에서도 같은 extension을 `manifest.json`의 `extensions`(또는 `useConfig.extensions`로 참조하는 `localextensions.xml`)에 넣으면 된다. 1-2-0에서 우선순위를 낮춘 CCv2 조사 때 다시 확인한다.

## 4. 남은 확인 사항

1. **설치본 recipe와의 실제 대조**: SAP 문서의 recipe 페이지는 모듈 단위로만 적혀 있다. 정확한 extension 목록은 설치 zip의 `installer/recipes/cx_features_enabled/build.gradle`(그리고 그것이 상속하는 recipe)의 `extName` 목록이다. 이 목록을 현행 `localextensions.xml`과 비교하면 composable storefront 관련 누락을 빠짐없이 확인할 수 있다. 이 저장소의 `javaTool/extension-analyzer`로 두 구성을 각각 분석해 `extensions.csv`를 비교하는 방법도 있다.
2. **B2B 기능별 요건**: 현행은 B2B(`mb2baddon`, `b2bocc` 활성)다. composable storefront의 B2B 기능(조직 관리, 승인, 주문서 등)마다 추가 OCC extension이 필요한지는 각 기능 페이지의 Requirements를 개별로 확인해야 한다. 공식 샘플 `localextensions.xml`에는 `b2bpunchoutocc`, `savedorderformsocc`, `consignmenttrackingocc` 등이 있다([(*10)](#ref10)). 현행에서 쓰는 기능에 대응하는 것만 고른다.
3. **현행 addon의 대체**: 현행 활성 목록의 deprecated AddOn(`assistedservicestorefront`, `commerceorgaddon`, `smarteditaddon` 등)은 JSP storefront용이다. composable storefront에서는 위 OCC extension과 composable storefront 라이브러리가 그 역할을 한다. 제거 여부는 1-2-4(이행 대상 extension)와 함께 정리한다.

## 5. 근거 URL

본문의 `(*번호)`는 아래 표의 같은 번호를 가리킨다. 본문에서 번호를 누르면 해당 행으로 이동한다.

| 번호 | 문서 | URL | 이 문서에서 근거로 쓴 내용 |
|---|---|---|---|
| <a id="ref1"></a>**(\*1)** | SAP Help Portal: *Installing SAP Commerce Cloud 2211 for use with Composable Storefront* | https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/cfcf687ce2544bba9799aa6c8314ecd0/6a04941777e242508bdd1dc395a15553.html | `cx`를 복사해 `cx-for-spa`를 만들고 `spartacussampledata` 주석 해제. OCC 클라이언트 ImpEx. commercewebservices처럼 OCC를 지원하는 extension을 포함하면 자체 샘플 데이터를 써도 된다는 설명 |
| <a id="ref2"></a>**(\*2)** | SAP Help Portal: *Installing SAP Commerce Cloud 2211-jdk21 for use with Composable Storefront* | https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/cfcf687ce2544bba9799aa6c8314ecd0/928ce101922944e3b546cf39d9831a4d.html | `cx_features_enabled`를 복사해 `cx_features_enabled_for_spa`를 만듦. `loginpageuri.allowed.hosts`, `SameSite`, `sopmock` 설정. public OAuth 클라이언트. 샘플 custom.properties의 `occ.rewrite.overlapping.paths.enabled`, `corsfilter*` 설명 |
| <a id="ref3"></a>**(\*3)** | SAP Help Portal: *cmsocc Extension* | https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/b5a3f3e726424689867ecbbd7de22230.html?version=v2211 | OCC CMS REST API 제공. `cmsoccaddon`의 extension 버전. WCMS Module 소속. 수동 설치 시 `localextensions.xml` 또는 `manifest.json`에 추가 |
| <a id="ref4"></a>**(\*4)** | SAP Help Portal: *Payment in OCC* / *acceleratorocc Extension* | https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8c261cad866910149bcad3d2c5be5f37.html?version=v2211<br>https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/7e47d40a176d48ba914b50957d003804/bb335304972d47a2857b941741d3a3d3.html?version=v2211 | SOP 결제에는 `acceleratorocc`가 필요. `acceleratorfacades`, `acceleratorservices`에 의존하고 `acceleratorservices`가 Payment Gateway Mock을 제공. `acceleratorocc`는 Core Accelerator Module 소속 |
| <a id="ref5"></a>**(\*5)** | SAP Help Portal: *OCC API Implementation* | https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8b422f4b86691014b579bb20d6432cde.html?version=v2211 | `commercewebservices`는 OCC의 main extension. Commercewebservicescep 모듈은 `commercewebservices`, `commercewebservicestests`, `acceleratorocc`로 구성 |
| <a id="ref6"></a>**(\*6)** | SAP Help Portal (composable storefront): *Assisted Service Module* | https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/eaef8c61b6d9477daf75bff9ac1b7eb4/8b02b85517af4804a6cc3743f54ead07.html?version=2211 | Requirements: composable storefront의 ASM에는 `assistedservicewebservices` extension이 필요.<br>발췌(Requirements 절): "ASM in composable storefront requires the following SAP Commerce Cloud extensions:" 다음 목록에 "assistedservicewebservices extension" 하나만 있음. `assistedservicefacades`, `assistedservicestorefront`와 현행 ASM 사용 여부의 판정 방법은 이 페이지에 나오지 않음(2026-12-18 확인) |
| <a id="ref7"></a>**(\*7)** | SAP Help Portal (composable storefront): *Cross-Origin Resource Sharing (CORS)* | https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/cfcf687ce2544bba9799aa6c8314ecd0/fd2a6a98b4dc43c1873220e1deafc0f0.html?version=2211 | URL과 백엔드 extension의 대응: `/occ/v2/*` → `commercewebservices`, `/assistedservicewebservices/*` → `assistedservicewebservices`.<br>발췌(Resolving the CORS Error 절): "To know which extension serves which URL, you can use the following table" 다음 표(Webservice URL / Back End Extension Name)에 `/assistedservicewebservices/*` → `assistedservicewebservices` 행이 있음(2026-12-18 확인) |
| <a id="ref8"></a>**(\*8)** | SAP Help Portal (composable storefront): *Spartacus Sample Data Extension* | https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/cfcf687ce2544bba9799aa6c8314ecd0/edc7f3a95ac4424b9cc5077d86a62e36.html?version=2211 | `-spa` 사이트와 콘텐츠 카탈로그 생성. `JspIncludeComponent`를 `CMSFlexComponent`로 교체. page label을 `/`로 시작하도록 변경 등 |
| <a id="ref9"></a>**(\*9)** | SAP Help Portal (composable storefront): *SmartEdit Integration* | https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/962112809f9a48f9b36aa05b208b3731/266db66bf8a7423193f30b5cacccd7ce.html?version=2211 | Prerequisites: 2105 이상과 `spartacussampledata` 설치 |
| <a id="ref10"></a>**(\*10)** | SAP 공식 샘플 저장소: *SAP-samples/cloud-commerce-sample-setup* | 저장소: https://github.com/SAP-samples/cloud-commerce-sample-setup<br>`localextensions.xml`: https://github.com/SAP-samples/cloud-commerce-sample-setup/blob/main/core-customize/hybris/config/localextensions.xml<br>Release: https://github.com/SAP-samples/cloud-commerce-sample-setup/releases | README: CX recipe와 composable storefront 기반의 2211 시나리오(`commerceSuiteVersion` 2211-jdk21.18). `localextensions.xml`에 `commercewebservices`, `cmsocc`, `acceleratorocc`, `b2bocc`, `assistedservicewebservices`, `personalizationwebservices`, `spartacussampledata` 등이 포함됨. Release에서 `spartacussampledata`를 받음 |
| <a id="ref11"></a>**(\*11)** | SAP Help Portal (composable storefront): *Personalization Integration* | https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/962112809f9a48f9b36aa05b208b3731/06a12afbc2fc4daaa9d5c9bbd8b02690.html?version=2211 | 개인화 extension 설치가 요건. `corsfilter.commercewebservices.*`에 `occ-personalization-id`, `occ-personalization-time` 추가 |
| <a id="ref12"></a>**(\*12)** | SAP Help Portal: *Deprecated AddOn-Based OCC V2 Extensions - Removal from SAP Commerce Cloud 2211 in 2027* / *Common Pitfalls in Transition to New OCC Extensions* | https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/4a4f5d0d120340fc837106e68b894d74.html?version=v2211<br>https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/106d919b1af34efe9e3744f841af11ec.html?version=v2211 | AddOn 기반 OCC는 2205부터 deprecated. Core OCC AddOn(`cmsoccaddon`, `acceleratorwebservicesaddon`, `b2boccaddon` 등)은 2027년 Q1, 템플릿(`ycommercewebservices` 등)은 2027년 Q3 업데이트에서 제거 예정 |
| <a id="ref13"></a>**(\*13)** | SAP Help Portal: *Installer Recipes* (2211) | https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/8be4e0379b294fbabf36d26e7ca4169d/93f848b153934721bfb3902e5cf6af3c.html?version=v2211 | recipe별 포함 모듈. `cx_features_enabled`는 `cx`와 같은 모듈에 feature toggle을 켠 것(2211.4에서 추가). `cx_old_occ`는 OCC extension 대신 AddOn 버전 OCC를 씀 |

관련 문서(이 저장소): [../sap-commerce-2211-accelerator-occ-extensions.md](../sap-commerce-2211-accelerator-occ-extensions.md) (Accelerator에서 OCC를 쓰기 위한 extension 구성)
