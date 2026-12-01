# SAP Commerce Accelerator 표준기능별 엑스텐션 조사

- 조사일: 2026-12-01
- 목적: Accelerator 기반 현행 m프로그램을 분석할 때 사용할 표준기능과 엑스텐션의 대응 기준 정리
- 조사 범위: SAP Help Portal 공식 문서 및 SAP Community Q&A
- 버전 기준: SAP Commerce 2205·2211 문서 중심. m프로그램의 정확한 버전과 B2C·B2B 구성은 별도 확인 필요
- 확인 수준: 공개 문서 조사. m프로그램의 설정·소스와 대조한 실제 사용 여부 및 최소 필수 구성은 미확정

## 1. 조사 결론

SAP 공식 문서에서 **전체 엑스텐션 일람**과 **기능별 구성 엑스텐션**을 확인할 수 있다.

다만, 표준기능을 위한 필수 엑스텐션 전체 목록은 버전과 사용하는 기능을 정한 뒤 확정해야 한다. SAP는 전체 제공 목록, 모듈별 구성, 개별 엑스텐션의 의존성을 나누어 문서화한다. 공식 설치 안내도 사용할 기능의 모듈 문서와 의존성 다이어그램을 확인하도록 안내한다. [공식 기능 구성 안내][configure-functionality]

따라서 다음을 구분해 조사한다.

1. 전체 배포본에 제공되는 엑스텐션
2. 특정 기능 모듈을 구성하는 엑스텐션
3. 선택한 기능 구현에 필요한 직접·간접 의존 엑스텐션
4. 관리 화면, API, Storefront AddOn, 프로젝트 템플릿, 샘플 데이터, 테스트용 엑스텐션

**모듈 구성 목록에 포함되어 있다는 사실만으로 모든 운영 시스템의 필수 엑스텐션이라고 판단해서는 안 된다.**

## 2. 기준으로 사용할 공식 자료

| 공식 자료 | 확인할 수 있는 내용 | 분석에서의 용도 |
|---|---|---|
| [Extensions and AddOns — 2211][extensions] | 엑스텐션 이름, 설명, 디렉터리, 도입·deprecated·삭제 버전 | 엑스텐션 전체 일람 |
| [Modules — 2211][modules] | 기능 모듈과 그 모듈을 구성하는 엑스텐션 | 표준기능 → 엑스텐션 대응표 |
| [System Architecture of SAP Commerce Accelerator][accelerator-architecture] | Accelerator의 Storefront·Facade·Service 구조 | 표준 구현을 추적할 계층 확인 |
| [Extension Dependencies][dependencies] | `extensioninfo.xml`의 의존성 선언 및 자동 로딩 | 직접·간접 필수 의존성 확정 |

## 3. 표준기능별 주요 엑스텐션 일람

아래 표는 현행 분석을 시작하기 위한 주요 기능 매핑이다. **각 행은 기능 담당 엑스텐션이며, 전이 의존성을 모두 포함한 최소 설치 목록은 아니다.**

문서가 다루는 버전은 2205·2211 중심이며, 실제 필수 여부는 현행 버전의 배포본과 설정을 기준으로 확인한다.

| 표준기능·분석 영역 | 주요 엑스텐션 | 필수 여부를 판단할 기준·공식 근거 |
|---|---|---|
| 상품 카탈로그·카테고리·분류·동기화 | `catalog` | Platform의 카탈로그 기능 기반. [Platform Architecture][platform-architecture] |
| 기본 가격·세금·할인 | `europe1` | 기본 PriceFactory 사용 시 분석 대상. 고객·상품·수량·기간별 가격 등의 기반. [europe1 Extension][europe1] |
| 회원·장바구니·체크아웃 등 공통 커머스 처리 | `basecommerce`, `commerceservices`, `commercefacades` | Accelerator가 사용하는 공통 서비스·파사드 기반. 기능별 하위 의존성을 추가 확인. [Accelerator Architecture][accelerator-architecture] |
| Accelerator 공통 서비스·화면 기반 | `acceleratorservices`, `acceleratorfacades`, `acceleratorcms`, `acceleratorstorefrontcommons`, `addonsupport` | 표준 Accelerator 및 AddOn 구성을 조사할 공통 영역. [Core Accelerator Module][core-accelerator] |
| CMS 페이지·슬롯·컴포넌트 | `cms2`, `cms2lib`, `acceleratorcms` | `cms2`는 WCMS 핵심, `cms2lib`와 `acceleratorcms`는 표준 컴포넌트 제공. [WCMS Architecture][wcms], [Core Accelerator][core-accelerator] |
| 상품 검색·패싯 탐색 | `solrfacetsearch` | 표준 Solr 기반 검색 구현. 관리 화면과 Solr 서버 구성은 별도로 구분. [solrfacetsearch Extension][solrfacetsearch] |
| 검색 프로필·부스팅·패싯 운영 | `adaptivesearch`, `adaptivesearchsolr`, `adaptivesearchfacades` / 관리용 `adaptivesearchbackoffice` | Adaptive Search 사용 시 조사. [Adaptive Search Architecture][adaptive-search] |
| 재고 조회·매장별 재고·매장 수령 | `basecommerce`, `commerceservices` | 기본 재고 기능의 대부분을 제공. Warehouse와 BaseStore·PointOfService 연결도 필요. [Stock Management][stock] |
| 결제 | `payment`, `acceleratorservices` 및 사용 PSP의 연동 엑스텐션 | 표준 결제 프레임워크와 실제 결제사 연동을 함께 조사. [payment Extension][payment], [Accelerator Payment Configuration][payment-configuration] |
| 이메일 생성·발송 | `acceleratorservices`와 CMS·Process Engine 관련 의존성 | CMS 기반 이메일 생성과 비동기 발송 제공. [acceleratorservices Extension][acceleratorservices] |
| Promotion Engine 기반 프로모션 | `promotionengineservices`와 Rule Engine 관련 엑스텐션 / 관리용 `promotionenginebackoffice` | 관리용 엑스텐션은 `promotionsbackoffice`, `promotionengineservices`, `ruleenginebackoffice` 의존성을 명시. [promotionenginebackoffice Extension][promotion-backoffice] |
| 일반 쿠폰 | `couponservices`, `couponfacades` / 관리용 `couponbackoffice` | Promotion Engine 기반 쿠폰 사용 시 조사. 구형 `voucher`와 구분. [Coupon Module][coupon] |
| 고객별 My Coupons | `customercouponservices`, `customercouponfacades`, `customercouponaddon` | 고객에게 쿠폰을 할당하고 My Coupons 화면을 제공할 때 사용. [Customer Coupon Architecture][customer-coupon] |
| 상품 리뷰·평점 | `customerreview` | 표준 리뷰 기능 사용 시 조사. [Customer Reviews][reviews] |
| SmartEdit 콘텐츠 편집 | `smartedit`, `cmssmartedit`, 관련 Webservices / Storefront 연결용 `smarteditaddon` | SmartEdit 사용 시 필요. 전체 설치 목록과 AddOn 적용 절차를 확인. [SmartEdit 설치·이행 안내][smartedit-install] |
| 상담원 대행구매·지원 ASM | `assistedserviceservices`, `assistedservicefacades`, `assistedservicestorefront` | ASM 사용 시 서비스·파사드·Accelerator UI 구성. [ASM Architecture][asm] |
| 고객문의 티켓 | `ticketsystem`, `customerticketingfacades`, `customerticketingaddon` / 관리용 `ticketsystembackoffice`, `customersupportbackoffice` | 고객문의 및 상담 기능 사용 범위에 따라 구분. [Customer Service Architecture][customer-service] |

## 4. B2B 사용 시 추가 조사할 엑스텐션

| B2B 표준기능 | 주요 엑스텐션 | 공식 근거 |
|---|---|---|
| B2B 기본 업무·조직 데이터 | `b2bcommerce`, `b2bcommercefacades` | [B2B Commerce Architecture][b2b-commerce] |
| 주문 승인·승인 권한 | `b2bapprovalprocess`, `b2bapprovalprocessfacades` | 제공 프로세스는 프로젝트 구현의 출발점·예제로 설명됨. [B2B Commerce Architecture][b2b-commerce] |
| Accelerator B2B 화면·동작 | `b2bacceleratorservices`, `b2bacceleratorfacades`, `b2bacceleratoraddon` | [B2B Accelerator Architecture][b2b-accelerator] |
| 조직·사용자·예산·원가센터 관리 화면 | `commerceorgaddon` 및 B2B 기반 의존성 | [commerceorgaddon][commerceorgaddon] |

위 표도 B2B 전체 기능의 확정 최소 설치 목록은 아니다. 관리 화면이나 개별 선택 기능은 해당 버전의 모듈·설치 문서와 현행 소스로 추가 확인한다.

## 5. 현행 프로그램 분석 시 구분할 사항

### 5.1 템플릿과 프로젝트 구현

`yacceleratorstorefront`, `yacceleratorfacades` 등은 프로젝트를 생성하는 템플릿이다. 실제 분석에서는 여기서 생성한 프로젝트 엑스텐션을 찾아 연결해야 한다. 예를 들어 `mstorefront`, `mfacades`는 설명을 위한 가상 이름이며, m프로그램의 실제 엑스텐션 이름으로 확인한 것은 아니다. [Storefront 템플릿 설명][storefront-template]

### 5.2 샘플 데이터와 운영 기능

`apparelstore`, `electronicsstore`, `powertoolsstore` 등의 참조 데이터와 테스트 엑스텐션은 별도 분류한다. 설치 레시피는 개발·데모 용도이므로 레시피 전체를 운영 최소 필수로 해석하면 과대 산정된다. [Accelerator 설치 안내][accelerator-install], [Installer Recipes 안내][installer]

### 5.3 엑스텐션 등록과 실제 사용

`localextensions.xml`에 직접 적혀 있지 않아도 다른 엑스텐션의 의존성으로 로드될 수 있다. 따라서 해당 파일만 읽어 전체 로딩 목록을 확정해서는 안 된다. [로딩 설정][loading]

AddOn은 엑스텐션 등록에 더해 Storefront에 적용하는 설치 절차도 확인해야 한다. [AddOn 설치][addon-install]

분석 과정에서는 다음 근거를 함께 확인한다.

1. `localextensions.xml` 및 해당 환경의 빌드·배포 구성
2. `extensioninfo.xml`의 `requires-extension` 직접·간접 의존성
3. Storefront AddOn 적용 상태와 관련 설정
4. 실제로 선택된 Spring Bean, 서비스·파사드 호출, 데이터 및 프로세스 설정

위 네 항목은 이 조사 결과를 현행 소스 분석에 적용하기 위한 조사 기준이다. 공개 문서만으로 m프로그램의 실제 사용 여부가 확인된 것은 아니다.

## 6. SAP Community Q&A 확인 결과와 버전 주의사항

SAP Community에도 [기본 Accelerator에 필요한 엑스텐션 목록을 묻는 Q&A][community-extensions]가 있다. 다만 해당 답변은 2015년의 5.x 구성이다. 따라서 질문과 답변의 대상 버전을 확인한 후 보조 자료로 사용한다.

실제로 `secureportaladdon`은 2205에서 삭제되고, 관련 기능이 `b2bcommerce`, `b2bcommercefacades`, `b2bacceleratorservices`, `b2bacceleratoraddon` 등으로 이동했다. 오래된 Q&A의 엑스텐션 목록을 현재 버전의 필수 목록으로 그대로 사용해서는 안 된다. [공식 2105→2205 변경 안내][b2b-upgrade]

## 7. m프로그램 조사표 권장 형식

| 표준기능 | 담당 엑스텐션 | 직접·간접 의존성 | 프로젝트 구현 | 실제 사용 근거 | 버전 | 공식 출처 | 판정 |
|---|---|---|---|---|---|---|---|
| 조사 대상 기능 | 표준 구현을 제공하는 엑스텐션 | `requires-extension` 및 추가 구성 | 생성·확장·대체한 현행 엑스텐션과 클래스 | 호출 경로, Bean 설정, 데이터, 프로세스 등 | 실제 설치 버전 | 해당 버전의 공식 문서 | 공통 기반 / 기능 사용 시 필수 / 관리·API용 / 샘플·테스트 / 미사용·미확정 |

이 문서는 위 조사표 중 **표준기능 → 담당 엑스텐션**의 출발점이다. m프로그램에서의 실제 필수·사용 여부는 현행 설정과 소스를 대조해 확정한다.

## 참고 문서

본문의 문서 제목을 클릭하면 해당 SAP 문서로 이동한다. 링크 대상에는 2205·2211 문서가 함께 있으므로 적용할 때 문서의 버전 선택과 실제 설치본을 대조한다.

[configure-functionality]: https://help.sap.com/docs/SAP_COMMERCE/a74589c3a81a4a95bf51d87258c0ab15/7ec3a2b88c904e2e8233c1f51e06739d.html?locale=en-US
[extensions]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/8bc0c14886691014a0d4f274a720596f.html
[modules]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/8be4e0379b294fbabf36d26e7ca4169d/84656df78e5f4bd4a154a13c8ac94326.html?version=v2211
[accelerator-architecture]: https://help.sap.com/docs/SAP_COMMERCE/4c33bf189ab9409e84e589295c36d96e/8af175d486691014b2b288856acd9bfc.html
[dependencies]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/20125f0eca6340dba918bda360e3cdfa/8bbf3a9d86691014aa4189bf3ac0eb88.html
[platform-architecture]: https://help.sap.com/docs/SAP_COMMERCE/d0224eca81e249cb821f2cdf45a82ace/515a258960e346348ae82692601812e3.html
[europe1]: https://help.sap.com/docs/SAP_COMMERCE/d0224eca81e249cb821f2cdf45a82ace/8bbb162786691014b77c9c31c0aa6b72.html
[core-accelerator]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/7e47d40a176d48ba914b50957d003804/39e28ede65114f05aaf4586d848a9b52.html
[wcms]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/4cf11877c72143419a948f06943c62d3.html
[solrfacetsearch]: https://help.sap.com/docs/SAP_COMMERCE/d0224eca81e249cb821f2cdf45a82ace/8c608c75866910148920824064c5b6ba.html?version=2205
[adaptive-search]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/f5d544edf7bf4e12a0587d7fc227704c.html
[stock]: https://help.sap.com/docs/SAP_COMMERCE/4c33bf189ab9409e84e589295c36d96e/8aef948986691014bd5bbb9f2ecfb33f.html
[payment]: https://help.sap.com/docs/SAP_COMMERCE/9d346683b0084da2938be8a285c0c27a/8c25f07586691014bc1fecf207503685.html
[payment-configuration]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/7e47d40a176d48ba914b50957d003804/8adacdbe866910149d98e203e963da8f.html
[acceleratorservices]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/7e47d40a176d48ba914b50957d003804/8abddeed86691014be559318fab13d44.html
[promotion-backoffice]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/d12d741030f94abab7dfabf2628c22dd.html
[coupon]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/d35c247bac2d4c91a6ca4501b63cb2b4.html
[customer-coupon]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/97d91d0c7c3449e6ba4412d721535d6a.html
[reviews]: https://help.sap.com/docs/SAP_COMMERCE/4c33bf189ab9409e84e589295c36d96e/8acd9bc386691014a4fc9ae69914f84a.html
[smartedit-install]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/8ba63c5a78a8464ca05cb3513af0d39e.html?version=v2211
[asm]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/5701bb4dc6d447a69d49aa6d7f06d3e9.html
[customer-service]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/0bd377c59ffd4d82bffe5a5e096fbf71.html
[b2b-commerce]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/7e47d40a176d48ba914b50957d003804/7b2a5b736ff541398ea970c77e15de62.html
[b2b-accelerator]: https://help.sap.com/docs/SAP_COMMERCE/4c33bf189ab9409e84e589295c36d96e/aff8b8f2a09845979f095a89aa2d99d5.html
[commerceorgaddon]: https://help.sap.com/docs/SAP_COMMERCE/4c33bf189ab9409e84e589295c36d96e/8acaf4d986691014b398dcfa5fe15c1f.html
[storefront-template]: https://help.sap.com/docs/SAP_COMMERCE/4c33bf189ab9409e84e589295c36d96e/8afb4cf986691014b339d7981bf96587.html
[accelerator-install]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/8ab6a84e86691014b935a582ca5ef6fc.html
[installer]: https://help.sap.com/docs/SAP_COMMERCE/a74589c3a81a4a95bf51d87258c0ab15/8c46c266866910149666a0fe4caeee4e.html
[loading]: https://help.sap.com/docs/SAP_COMMERCE/b490bb4e85bc42a7aa09d513d0bcb18e/cce26d8ef435425fb9e054d91794148c.html
[addon-install]: https://help.sap.com/docs/SAP_COMMERCE/9d346683b0084da2938be8a285c0c27a/8adf7365866910149ceb975f778d809d.html
[community-extensions]: https://community.sap.com/t5/crm-and-cx-q-a/what-are-the-extensions-localextensions-xml-required-to-setup-default/qaa-p/12010530/highlight/true
[b2b-upgrade]: https://help.sap.com/docs/SAP_COMMERCE/a74589c3a81a4a95bf51d87258c0ab15/69c0d5d94a5942b3a56326003b323613.html
