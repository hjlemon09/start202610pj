# `bin/custom` extension의 이행 조사 범위와 분류 기준

Accelerator에서 Composable Storefront(Spartacus, 2211)로 이행할 때, `bin/custom`의 어느 extension을 조사하고 어떻게 분류할지 정리한 문서입니다.

- 작성일: 2026-12-22
- 표기: **[확인]**은 SAP 공식 자료로 확인한 내용, **[판단]**은 Accelerator의 일반적인 구조에서 판단한 내용입니다. [판단]은 우리 프로젝트의 소스로 확인해야 합니다.
- `xxxstorefront`, `xxxfacades`는 우리 프로젝트의 storefront, Facade extension을 가리킵니다.

## 1. 결론

1. "storefront 화면만 Spartacus로 바꾼다"가 아니라, **"화면과 그 입구인 웹 계층을 바꾸고, 업무 로직은 재사용한다"**로 봅니다.
2. 상세 조사의 대상은 **`xxxstorefront`와 의존관계에 있는 `bin/custom` extension**입니다. 의존관계는 양방향(storefront가 의존하는 것, storefront에 의존하는 것)으로, 간접 의존까지 봅니다.
3. 나머지 활성 `bin/custom` extension은 의존관계가 없어도 영향을 줄 수 있으므로(3-2.) **가벼운 확인만** 합니다(3-3.). 해당하는 것이 있으면 상세 조사 대상에 추가합니다.
4. extension은 이행 필요/불필요가 아니라 **A~D 네 가지**로 분류합니다(4.).

## 2. 이행으로 무엇이 바뀌나

```text
현행:    JSP → storefront의 Controller(웹 세션) → Facade → Service → DB
이행 후: Spartacus → OCC API(토큰 인증)         → Facade → Service → DB
```

| 부분 | 변화 | 구분 |
|---|---|---|
| JSP, 커스텀 CMS 컴포넌트 | 커스텀 CMS 컴포넌트는 새 Angular 컴포넌트가 필요하다. Accelerator에서 직접 마이그레이션하는 방법은 없다 | [확인] [FAQ][faq] |
| CSS 등 스타일 | Accelerator의 것을 그대로 가져올 수 없다 | [확인] [FAQ][faq] |
| 커스텀 기능 | Composable Storefront용 API가 필요하다 | [확인] [FAQ][faq] |
| storefront의 Controller, Form, Validator, Filter, Interceptor | OCC 요청은 storefront 웹 애플리케이션을 거치지 않으므로 실행되지 않는다. 여기에 있던 업무 로직은 OCC나 Facade로 옮긴다 | [판단] |
| 웹 세션에 의존하는 로직 | OCC v2는 stateless이다([확인] [SAP Learning][occ]). 요청 사이에 세션에 값을 저장해 두는 로직은 그대로 쓸 수 없다([판단]) | 왼쪽에 표시 |
| Facade, Service, DB | 대부분 그대로 사용한다. 커스텀 로직이 OCC에서도 실행되는지, 커스텀 필드가 API 응답에 나오는지는 확인한다 | [판단] |

## 3. 조사 범위

### 3-1. 의존 방향마다 의미가 다르다

| 방향 | 의미 |
|---|---|
| storefront**가 의존하는** extension | 화면에서 쓰던 로직. 대부분 남기지만, OCC에서도 같은 결과가 나오는지 확인 |
| storefront**에 의존하는** extension | storefront를 빼면 의존 대상이 없어짐. 의존을 끊어야 함 |

보통은 storefront가 Facade, core에 의존하므로, storefront**에 의존하는** 쪽만 조사하면 대부분을 놓칩니다.

### 3-2. 의존관계가 없는 extension도 확인하는 이유

`requires-extension`은 빌드와 로딩 순서를 위한 선언일 뿐, 실행 중의 영향 관계를 모두 보여 주지는 않습니다. 모든 활성 extension의 core Spring 설정은 하나의 공용 컨텍스트에 올라가므로, storefront와 의존관계가 없는 extension도 storefront가 쓰는 동작을 바꿀 수 있습니다. 이 절은 [판단]입니다.

예(가상의 extension):

```text
xxxstorefront ──▶ xxxfacades ◀── xxxpricing
```

`xxxpricing`은 `xxxfacades`에만 의존하고, storefront와는 어느 방향으로도 의존관계가 없습니다. `xxxpricing`이 가격 계산 Bean을 재정의하고, 그 안에서 storefront의 Filter가 세션에 넣어 둔 값을 읽는 경우는 다음과 같습니다.

- 현행: Filter가 값을 넣으므로 정상 동작한다.
- 이행 후: OCC 요청은 그 Filter를 거치지 않아 값이 비어 있다. 빌드 오류 없이 결과만 달라질 수 있다.

따라서 의존관계가 없는 extension에서는 다음 **네 가지**만 확인합니다.

| 확인할 것 | 확인하지 않으면 |
|---|---|
| 웹 세션 값이나 웹 계층에 기대는 공용 로직(Bean 재정의, Interceptor, 이벤트 처리 등) | 위의 예처럼 결과가 달라짐 |
| `acceleratorstorefrontcommons` 등 deprecated extension에 의존 | 나중에 그것을 제거할 때 빌드가 깨짐 |
| 기존 커스텀 OCC extension | 이미 있는 API를 다시 만들거나, 새 API와 충돌함 |
| JSP용 CMS 데이터(ImpEx) | Spartacus에서 표시할 수 없는 컴포넌트가 남음 |

Bean을 재정의한다는 것만으로는 확인 대상이 아닙니다. 재정의한 Bean은 OCC에서도 대체로 그대로 동작하므로, 세션이나 웹 계층에 기대는 경우만 봅니다.

AddOn은 보통 의존관계로 찾을 수 있습니다. `ant addoninstall`이 설치 대상의 `extensioninfo.xml`에 AddOn을 추가하기 때문입니다. 공식 문서에서 확인한 것은 OCC 웹 서비스에 설치하는 경우이며([확인] [Creating an AddOn for OCC Web Services][occaddon]), storefront에 설치하는 경우도 같다고 봅니다([판단]). 실제 `xxxstorefront`의 `extensioninfo.xml`로 확인합니다.

### 3-3. 진행 방법

| 단계 | 대상 | 할 일 |
|---|---|---|
| 1. 상세 조사 | `xxxstorefront`와 의존관계에 있는 `bin/custom` extension | 4.의 기준으로 분류하고 리소스 단위로 조사 |
| 2. 가벼운 확인 | 나머지 활성 `bin/custom` extension | 3-2.의 네 가지에 해당하는지만 검색해서 확인. 있으면 1.에 추가. 없으면 조사하지 않아도 된다는 근거로 남김 |
| 3. 제외 | 1, 2 어디에도 해당하지 않는 extension(배치, 외부 연동 등) | 용도를 담당자에게 확인한 뒤 제외 |

활성이 아닌(`NOT_SELECTED`) extension은 우선 제외합니다.

## 4. 분류 기준

이 extension이 브라우저 화면(JSP)이나 웹 세션과 연결되어 있는지로 나눕니다. 폴더 위치나 이름만으로는 나눌 수 없습니다. 이 기준은 [판단]입니다.

| 분류 | 판단 근거 | 할 일 |
|---|---|---|
| **A. 대체** | JSP, tag, `_ui`, MVC Controller, `acceleratoraddon/web`이 있음 | 화면은 Angular로, 서버 로직은 OCC나 Facade로 옮김 |
| **B. 수정** | 화면은 없지만 `acceleratorstorefrontcommons`, `addonsupport`, storefront, 그 밖의 deprecated extension에 의존함 | 의존을 제거하거나 대체 |
| **C. 동작 확인** | 화면에서 쓰던 Facade, Populator, Service | 코드는 유지. 필요한 API가 있는지, 커스텀 로직이 OCC에서도 실행되는지 확인 |
| **D. 대상 외** | 배치, 외부 연동, Backoffice 전용 등 화면과 무관함 | 이번 이행에서는 그대로 둠 |

- 하나의 extension에 버릴 코드와 남길 코드가 섞여 있을 수 있습니다. 여러 분류에 해당하면 해당하는 할 일을 모두 합니다.
- **가장 놓치기 쉬운 것은 C입니다.** 빌드는 되는데 동작이 달라질 수 있기 때문입니다.

### C에서 확인할 것

- `SessionService`나 `HttpSession`에 저장한 값을 쓰는 코드
- storefront의 Filter, Interceptor, Validator에서만 처리하던 로직
- Data 객체에 추가한 커스텀 필드. WsDTO와 그 매핑에도 추가해야 API 응답에 나옴

## 5. 도구로 후보 찾기

아래 결과는 **후보**입니다. 확정은 사람이 합니다.

| 분류 | 도구와 결과 | 조건 |
|---|---|---|
| A | [accelerator-extension-classifier](../javaTool/accelerator-extension-classifier/README.md) `accelerator-extensions.csv` | `accelerator_label`이 `ACCELERATOR_UI`. 단, `acceleratorstorefrontcommons`나 `addonsupport`에 의존하기만 해도 이 라벨이 붙으므로, 화면 파일이 없으면 B |
| A 또는 D | 위와 같음 | `FRONTEND_CANDIDATE`. 관리 화면일 수도 있으므로 직접 확인 |
| B | 위와 같음 | `ACCELERATOR_UI_DEPENDENT` |
| B | [extension-deprecation-by-sap](../javaTool/extension-deprecation-by-sap/README.md) `agg_extension_result.csv` | `in_route`가 `TRUE`이고 `depth`가 `1`. `2` 이상이면 중간 extension이 원인일 수 있으므로 그쪽을 먼저 확인 |
| C | [extension-dependency-tree-analyzer](../javaTool/extension-dependency-tree-analyzer/README.md) `route-related-custom.csv` | `extension`이 `xxxstorefront`인 행의 `related_extension` 중, A와 B가 아닌 것 |
| D | - | 위의 어디에도 해당하지 않고, 3-2.의 네 가지에도 해당하지 않는 것 |

`NOT_ACCELERATOR_UI`는 "화면 근거가 없다"는 뜻이지 "이행이 필요 없다"는 뜻이 아닙니다.

### 상세 조사 대상과 가벼운 확인 대상 나누기

`route-related-custom.csv`에서 다음 둘 중 하나에 해당하면 상세 조사 대상, 둘 다 아닌 활성 `bin/custom` extension이 가벼운 확인 대상입니다.

- `extension`이 `xxxstorefront`인 행의 `related_extension`에 나옴(storefront가 의존)
- `related_extension`이 `xxxstorefront`인 행의 `extension`에 나옴(storefront에 의존)

`extension` 열에는 이름 뒤에 `(custom)` 같은 표시가 붙고, `related_extension` 열에는 이름만 있습니다. 두 번째 조건까지 보려면 `extension-dependency-tree-analyzer`를 `bin/custom` 전체를 대상으로 실행한 결과가 필요합니다.

## 6. 남은 확인 사항

- 가벼운 확인 대상이 실제로 몇 개인지
- `xxxstorefront`의 `extensioninfo.xml`에 설치된 AddOn이 모두 들어 있는지
- storefront가 두 개 이상 있는지. 있으면 storefront마다 같은 방법으로 조사

## 7. 관련 문서

- [teamTask/1.1.9.deprecated_related_extensions.md](teamTask/1.1.9.deprecated_related_extensions.md): storefront가 직접 의존하는 deprecated extension의 조사
- [scaffold/mocc-mstorefront-mfacade-qa.md](scaffold/mocc-mstorefront-mfacade-qa.md): storefront 안의 것을 어디로 옮기는지
- [sap-migration-pitfalls/storefront-migration-investigation-purpose.md](sap-migration-pitfalls/storefront-migration-investigation-purpose.md): 빌드는 되지만 동작이 달라지는 사례를 조사하는 목적
- [form-validator/form-validator-migration-guide.md](form-validator/form-validator-migration-guide.md): Form, Validator의 이행
- [occ_api/occ-resource-identification.md](occ_api/occ-resource-identification.md): OCC extension을 찾는 방법

## 8. 출처

- [Composable Storefront FAQ (SAP Help, 2211)][faq]
- [Introducing the Omni Commerce Connect Module (SAP Learning)][occ]
- [Creating an AddOn for OCC Web Services (SAP Help, 2211, deprecated)][occaddon]

[faq]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/36e63775a06d460c8f7ceb2368e96a13.html?version=2211
[occ]: https://learning.sap.com/courses/mastering-the-technical-essentials-of-sap-commerce-cloud/omni-commerce-connect-restful-web-services_a60bebeb-75bc-4a6d-972b-96c17363b909
[occaddon]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8b96a80f8669101482d4f3c1e27b4eb6.html?version=v2211
