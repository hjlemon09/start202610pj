# mstorefront가 의존하는 deprecated 엑스텐션의 대체 조사

## 문서 정보

- 조사일: 2026-12-18
- 갱신일: 2026-12-22(`commerceorgaddon`, `selectivecartsplitlistaddon`의 짝지은 근거와 판정을 [D09][d09], [D11][d11], [D12][d12]로 보완하고, `commerceorgaddon`의 백엔드를 [D13][d13]으로 확인. `selectivecartaddon`으로 이행할 이유가 없다는 점과, 이 AddOn 없이 활성화하는 방법에 대한 Joule의 답변([D14][d14])을 추가)
- 대상: SAP Commerce **2211**(Composable Storefront 2211 가이드)
- 질문: mstorefront(JSP Storefront)를 mocc(OCC) 기반으로 이행할 때, mstorefront가 의존하는 deprecated 엑스텐션 5개에 대해 SAP가 어떤 migration plan(이전 계획)을 상정하는지 찾아보면 어떤 엑스텐션이 그 기능을 대신하는지 알 수 있는가
- 대상 엑스텐션: `acceleratorstorefrontcommons`, `addonsupport`, `assistedservicestorefront`, `commerceorgaddon`, `selectivecartsplitlistaddon`
- 관련 문서: [Composable Storefront 사용을 위한 localextensions.xml 구성 조사](composable-storefront-required-extensions.md), [1.1.9. 조사내용](../teamTask/1.1.9.md)

## 1. 결론

- **Deprecation Status의 Mitigation plan 열만으로는 대신할 엑스텐션을 알 수 없다.** 5개 모두 같은 문구이고, 엑스텐션 이름 없이 이전 계획을 권하는 안내와 두 문서 링크만 있다. [D01][d01] [D02][d02] [D03][d03]
- SAP는 "엑스텐션 A → 엑스텐션 B" 형식의 1:1 대응표를 제공하지 않는다. **대응은 Composable Storefront의 기능 단위로, 각 기능 페이지의 Requirements가 요구하는 백엔드 엑스텐션으로 찾는다.** [D02][d02] [D04][d04]
- 기능 페이지로 찾은 결과(현행 엑스텐션과 기능의 짝짓기는 이름, Module, 공식 문서에 적힌 역할 기준의 판단, 3절 참조):
  - `assistedservicestorefront`: 대응 기능(ASM)을 이름·Module로 고르면, 그 기능이 요구하는 `assistedservicewebservices`가 공식 문서로 확인된다.
  - `commerceorgaddon`: 대응 기능은 B2B Commerce Organization이다. 둘 다 B2B 조직 관리 기능이라는 점이 공식 문서로 확인된다. 기능 페이지에는 프런트엔드 라이브러리만 나오지만, 조직 관리 API의 Controller가 `b2bocc`에 있는 것이 2211 Javadoc으로 확인된다. [D13][d13]
  - `selectivecartsplitlistaddon`: 대응 기능은 Selective Cart다. 둘 다 「나중에 구매」(save for later) 기능이다. 다만 그 기능이 요구하는 `selectivecartaddon`(deprecated)도 같은 이유로 deprecated 되었으므로 이 엑스텐션으로 이행할 이유가 없고([D01][d01]), 대신할 OCC 엑스텐션은 문서에 없다.
  - `acceleratorstorefrontcommons`, `addonsupport`: 대신할 것이 없고, 이행하면 역할이 없어진다(추론).

## 2. Deprecation Status의 내용

| Deprecated Component | Module | Announced deprecation with | Planned deletion |
|---|---|---|---|
| `acceleratorstorefrontcommons` | core-accelerator | 2205 | No date |
| `addonsupport` | core-accelerator | 2205 | No date |
| `assistedservicestorefront` | assisted-services | 2205 | No date |
| `commerceorgaddon` | b2b-accelerator | 2205 | No date |
| `selectivecartsplitlistaddon` | selective-cart | 2205 | No date |

[D01][d01]

- Reason for deprecation(5개 공통): Accelerator UI와 구형 OCC 템플릿 엑스텐션의 deprecation은 모던한 headless 커머스를 제공한다는 SAP Commerce Cloud의 비전에 맞춘 것이라는 문구다.
- Mitigation plan(5개 공통): 제거일은 정해지지 않았지만 더 현대적인 대안으로의 이전 계획을 권하고, 다음 두 문서를 안내한다.

### 2-1. 링크된 문서 1: Changes to Planned Removal Date for Deprecated Accelerator UI and Extensions

[D02][d02]

- 2026년 6월 갱신으로, Accelerator UI 템플릿 엑스텐션은 향후 업데이트 릴리스에서 제거하지 않으며 고정 제거일이 없다. Planned deletion이 No date인 이유다.
- headless로의 전환은 계속 강하게 권장한다.
- Accelerator의 백엔드 기능 모듈은 deprecated가 아니고, deprecated는 Accelerator UI 템플릿 컴포넌트와 관련 AddOn뿐이라는 Note가 있다.
- 시작 방법:
  1. Composable Storefront의 Feature Compatibility Matrix([D04][d04])로 필요한 기능이 이미 있는지 확인한다.
  2. 없는 기능은 SAP 담당자에게 전한다.
  3. 이전을 계획한다.
- 엑스텐션별 대체표는 없다.

### 2-2. 링크된 문서 2: Deprecated AddOn-Based OCC V2 Extensions - Removal from SAP Commerce Cloud 2211 in 2027

[D03][d03]

- AddOn 기반 OCC v2 엑스텐션(OCC 템플릿과 관련 AddOn)의 제거 일정이다. Core OCC AddOn은 2027년 Q1, 템플릿 엑스텐션은 2027년 Q3 업데이트에서 제거된다.
- 이 문서의 5개 엑스텐션(JSP Storefront 쪽)의 대체는 다루지 않는다.

## 3. 대응표

- **현행 엑스텐션과 기능의 짝짓기는 SAP 공식 대응이 아니다.** SAP는 엑스텐션별 대체표를 제공하지 않으므로([D01][d01] [D02][d02] [D03][d03]), 엑스텐션 이름, Deprecation Status의 Module 열, 공식 문서에 적힌 엑스텐션의 역할([D09][d09] [D11][d11])을 보고 Feature Compatibility Matrix([D04][d04])에서 가장 가까운 기능을 골랐다(조사자의 판단). 각 행의 근거는 「짝지은 근거」 열에 적었다.
- 기능을 정한 뒤, 그 기능 페이지의 Requirements(또는 Prerequisites)를 확인했다. 「기능 페이지가 요구하는 백엔드 엑스텐션」 열은 공식 문서에 적힌 내용이다.

| 현행 엑스텐션 | 대응하는 Composable Storefront 기능 (Matrix의 CS 버전 / Commerce 버전) | 짝지은 근거 | 기능 페이지가 요구하는 백엔드 엑스텐션 | 판정 |
|---|---|---|---|---|
| `assistedservicestorefront` | Assisted Service Module (1.3 / 2105) | **이름·Module 일치(판단).** Module이 `assisted-services`이고([D01][d01]), 이름의 assistedservice가 기능 이름 Assisted Service와 같다. 이 짝을 직접 적은 공식 문서는 없다. | `assistedservicewebservices`. Requirements 목록에 이것 하나만 있다. [D05][d05] | **공식 근거 있음.** `assistedservicewebservices`를 추가한다. |
| `commerceorgaddon` | B2B Commerce Organization (3.0 / 2105) | **역할 일치(판단).** 이 AddOn은 B2B Accelerator 사이트에 조직 관리 기능을 제공하고([D09][d09]), 기능 페이지도 B2B 조직(예산, 비용 센터, 구매 한도, 부서, 사용자, 사용자 그룹)의 관리를 다룬다([D06][d06]). 이 짝을 직접 적은 공식 문서는 없다. | 없음. Prerequisites에는 프런트엔드의 Organization feature library(`@spartacus/organization`, [D12][d12])만 있고, 백엔드 엑스텐션 이름은 없다. [D06][d06] | **백엔드는 `b2bocc`(2211 Javadoc으로 확인).** 부서, 사용자, 사용자 그룹, 예산, 비용 센터, 구매 한도의 Controller가 `b2bocc`에 있다. [D13][d13] `b2bocc`는 현행 활성 목록에 이미 있다. 현행에서 사용하는 기능이 모두 API에 있는지, 실제로 응답하는지 검증한다. |
| `selectivecartsplitlistaddon` | Selective Cart (1.5 / 2105) | **역할 일치(판단).** 이 AddOn은 장바구니 페이지에 나중에 구매할 상품의 목록을 따로 표시하고([D11][d11]), Composable Storefront의 Selective Cart도 "save for later" 기능이다([D07][d07]). Module도 `selective-cart`다([D01][d01]). 이 짝을 직접 적은 공식 문서는 없고, 화면 구성까지 같은지는 확인하지 않았다. | `selectivecartaddon`(deprecated). Requirements는 Commerce 1905.11 이상과 이 AddOn을 요구한다. `selectivecartsplitlistaddon`은 언급이 없다. [D07][d07] | **대응 기능은 있지만, `selectivecartaddon`으로 이행할 이유가 없다.** `selectivecartaddon`도 2205에서 `selectivecartsplitlistaddon`과 같은 이유로 deprecated 되었다. [D01][d01] 또한 SAP는 `selectivecartaddon`과 `selectivecartsplitlistaddon`의 동시 설치를 금지한다. [D11][d11] Selective Cart 모듈은 `selectivecartaddon`, `selectivecartfacades`, `selectivecartservices`, `selectivecartsplitlistaddon`으로 구성되고 대신할 OCC 엑스텐션은 없다. [D08][d08] |
| `acceleratorstorefrontcommons` | 해당 기능 없음 | **추론.** 특정 기능에 속하지 않는 JSP Storefront 공통 기반이므로 Matrix에서 짝을 찾지 않았다. | 없음 | **이행 후 불필요(추론).** JSP Storefront 공통 기반이므로 화면이 Composable Storefront(Angular)로 바뀌면 역할이 없어진다. 백엔드 API는 `commercewebservices` 등 OCC가 맡는다. [D10][d10] |
| `addonsupport` | 해당 기능 없음 | **추론.** 특정 기능에 속하지 않는 AddOn 설치 구조의 기반이므로 Matrix에서 짝을 찾지 않았다. | 없음 | **이행 후 불필요(추론).** JSP Storefront에 AddOn을 설치하는 구조의 기반이다. OCC는 AddOn이 아닌 extension 기반 구조로 Web 컨텍스트에 통합된다. [D10][d10] |

- "추론"으로 표시한 행은 공식 문서에 대체 관계가 적혀 있지 않고, 엑스텐션의 역할과 OCC 구조에서 판단한 것이다.
- `Selective Cart`가 JSP용 AddOn인 `selectivecartaddon`을 요구한다는 점은 문서에 적힌 그대로다. 그러나 이 AddOn도 deprecated이므로 이행 대상으로 삼지 않는다. 기능이 필요하면 이 AddOn 없이 CMS 컴포넌트 데이터와 cart 설정만으로 동작하는지 검증하고, 동작하지 않으면 커스텀 OCC API로 구현하는 방법을 검토한다.
  - SAP 공식 AI인 Joule은 Composable Storefront(버전 5 기준)의 Selective Cart가 `selectivecartaddon` 없이도 CMS 컴포넌트 데이터와 cart 설정으로 활성화된다고 답변했다. 참조 페이지는 [D14][d14]이다.
  - 그 페이지에서 CMS 컴포넌트 데이터와 cart 설정으로 활성화한다는 점은 확인된다. 그러나 Requirements에는 `selectivecartaddon`도 필요하다고 적혀 있다(버전 5.0, 2211 모두. [D14][d14] [D07][d07]). 「없이도」라는 부분은 공식 문서로 확인되지 않으므로, 실제 환경에서 검증한 후 채택한다.
- mocc가 이 엑스텐션들에 `requires-extension`으로 의존하고 있으면, 위 대응과 별도로 그 의존을 끊어야 이행이 끝난다. 의존 경로는 extension-dependency-tree-analyzer의 결과로 확인한다.

## 4. 출처

모두 SAP Help Portal이며 2026-12-18에 확인했다. [D11][d11]~[D14][d14]와 [D09][d09]의 엑스텐션 역할은 2026-12-22에 확인했다.

| ID | 문서 | 확인 내용 |
|---|---|---|
| [D01][d01] | Deprecation Status | Commerce Cloud 2211. 5개 엑스텐션의 Module, 2205 deprecated, Planned deletion No date. 발췌(5개 행 공통 Reason for deprecation 일부): "aligned with the SAP Commerce Cloud vision to provide a modern and headless commerce experience." Mitigation plan은 [D02][d02]와 [D03][d03]를 안내하고 대체 엑스텐션 이름은 없음. `selectivecartaddon`도 같은 사유로 2205 deprecated, Planned deletion No date(2026-12-22 확인) |
| [D02][d02] | Changes to Planned Removal Date for Deprecated Accelerator UI and Extensions | Commerce Cloud 2211 Accelerators. 2026년 6월부터 고정 제거일 없음. 백엔드 기능 모듈은 deprecated 아님. 시작 방법으로 Feature Compatibility Matrix 확인 |
| [D03][d03] | Deprecated AddOn-Based OCC V2 Extensions - Removal from SAP Commerce Cloud 2211 in 2027 | Commerce Cloud 2211. AddOn 기반 OCC의 제거 일정(Core OCC AddOn 2027년 Q1, 템플릿 2027년 Q3) |
| [D04][d04] | Feature Compatibility Matrix | Composable Storefront 2211 가이드. Assisted Service Module 1.3 / 2105, B2B Commerce Organization 3.0 / 2105, Selective Cart 1.5 / 2105 |
| [D05][d05] | Assisted Service Module | Composable Storefront 2211 가이드. 발췌(Requirements 절): "ASM in composable storefront requires the following SAP Commerce Cloud extensions:" 다음 목록에 `assistedservicewebservices` 하나 |
| [D06][d06] | B2B Commerce Organization | Composable Storefront 2211 가이드. Prerequisites는 Organization feature library만 적음 |
| [D07][d07] | Selective Cart | Composable Storefront 2211 가이드. 발췌(Requirements 절): "The selectivecartaddon AddOn is also required." |
| [D08][d08] | Selective Cart Architecture | Commerce Cloud 2211 Accelerators. 모듈 구성 4개 엑스텐션과 각 역할 |
| [D09][d09] | Extensions and AddOns | Commerce Cloud 2211. `b2bocc` 등 엑스텐션 일람. `commerceorgaddon`의 역할(조직 관리 기능 제공), `selectivecartaddon`의 deprecated(2205) |
| [D10][d10] | OCC Extension-Based Architecture | Commerce Cloud 2211. `commercewebservices`와 OCC 엑스텐션의 의존·Web 컨텍스트 통합 구조 |
| [D11][d11] | selectivecartsplitlistaddon AddOn | Commerce Cloud 2211 Accelerators. 장바구니 페이지에 나중에 구매할 상품 영역을 추가. `selectivecartaddon`과의 동시 설치 금지 |
| [D12][d12] | Schematics | Composable Storefront 가이드. `@spartacus/organization`이 B2B Commerce Organization에 필요한 기능을 포함 |
| [D13][d13] | de.hybris.platform.b2bocc.v2.controllers (Javadoc) | Commerce 2211. `OrgUnitsController`, `OrgCustomerManagementController`, `OrgUnitUserGroupsController`, `BudgetManagementController`, `B2BCostCentersController`, `OrderApprovalPermissionsController` |
| [D14][d14] | Selective Cart(버전 5.0) | Composable Storefront 5.0 가이드(Storefront Development Guide > Storefront Features). CMS 컴포넌트 데이터와 cart 설정으로 활성화. Requirements는 [D07][d07]과 같이 `selectivecartaddon`을 요구 |

[d01]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/8bb15ed586691014a948d1553f4947cf.html?version=v2211
[d02]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/1f1c6885781a4267a99c5d619d1f1edd.html?version=v2211
[d03]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/4a4f5d0d120340fc837106e68b894d74.html?version=v2211
[d04]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/7f4265e58242466aba453632401cdff4.html?version=2211
[d05]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/eaef8c61b6d9477daf75bff9ac1b7eb4/8b02b85517af4804a6cc3743f54ead07.html
[d06]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/7baec2c402ab439ebd36cf215b72bf3f.html?version=2211
[d07]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/c202453f2e7e4499930689dc65a1ecbd.html?version=2211
[d08]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/7e47d40a176d48ba914b50957d003804/923b6bd803734e168a6b2e7c1087caec.html?version=v2211
[d09]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/8bc0c14886691014a0d4f274a720596f.html
[d10]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/d46d19516961438f8939718e87ed787b.html?locale=en-US
[d11]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/7e47d40a176d48ba914b50957d003804/8a563cf7d503410c9c9e2ac3806c01d6.html?version=v2211
[d12]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/cfcf687ce2544bba9799aa6c8314ecd0/e38d45609de04412920a7fc9c13d41e3.html?locale=en-US
[d13]: https://help.sap.com/doc/9fef7037b3304324b8891e84f19f2bf3/2211/en-US/de/hybris/platform/b2bocc/v2/controllers/package-summary.html
[d14]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/eaef8c61b6d9477daf75bff9ac1b7eb4/c202453f2e7e4499930689dc65a1ecbd.html?version=5.0
