# mocc 생성 후 확인 사항: mstorefront, mfacade, coremodule

mocc(`yocc` 템플릿으로 만든 프로젝트용 OCC 엑스텐션)를 만들고 요청이 정상 동작하는 것을 확인한 뒤에 나온 질문 세 가지를 정리한다.

- mstorefront: Accelerator 시절의 storefront 엑스텐션
- mfacade: Accelerator 시절에 addon으로 mstorefront에 설치해 쓰던 Facade 엑스텐션

이 문서에는 SAP 공식 문서로 근거를 확인한 내용만 남긴다. 근거를 찾지 못한 내용은 지웠다.

---

## 1. mstorefront는 완전히 버려지나? 남은 것은 mocc로 옮기면 되나?

### SAP 공식 문서에서 확인된 것

[Composable Storefront FAQ][s-faq]

- Composable Storefront는 100% API 기반이며, SAP Commerce를 headless로 쓰고 OCC의 REST API를 호출한다.
- Accelerator(JSP 기반 템플릿)에서 Composable Storefront로 **직접 마이그레이션하는 방법은 없다.**
  - 커스텀 기능에는 Composable Storefront용 **API가 필요하다.**
  - Accelerator의 스타일은 그대로 가져올 수 없다.
  - 커스텀 CMS 컴포넌트는 **새 Angular 컴포넌트가 필요하다.**
- Composable Storefront와 Accelerator storefront를 **동시에 운영하는 것은 권장하지 않는다**(복잡하기 때문).
- Accelerator는 디릴리스 계획이 발표되어 있다.

[Creating an OCC Extension for OCC Web Services][s-occext]

- `commercewebservices`는 Commerce Facade의 일부를 REST 웹 서비스로 공개하며, 새 OCC 엑스텐션을 만들어 확장한다.
- OCC 엑스텐션은 REST Controller와 Spring Bean, 다국어 메시지를 추가해서 OCC 기능을 확장한다. Controller는 WsDTO를 반환한다.

[Converters and Populators][s-convpop]

- Data 객체는 Model 등 Service Layer 객체로부터 Converter와 Populator로 만들어진다.
- Facade는 항상 Converter로 Data 객체를 만들고, Populator로 내용을 채운다.
- Data 객체는 엑스텐션의 `beans.xml`에 정의한다.

### 정리: mstorefront 안의 것을 어디로 옮기나

| mstorefront 안의 것 | 옮길 곳 | 근거 |
|---|---|---|
| 커스텀 기능 중 화면이 서버에 요청해야 하는 것 | OCC API(REST Controller, WsDTO)로 만든다 → **mocc** | [FAQ][s-faq], [OCC Extension][s-occext] |
| Model을 Data 객체로 바꾸는 Converter·Populator와 Data 객체 정의 | Facade 레이어 → **mfacade** | [Converters and Populators][s-convpop] |
| JSP 화면, 커스텀 CMS 컴포넌트 | **Angular** 컴포넌트로 새로 만든다 | [FAQ][s-faq] |
| 스타일 | 그대로 가져올 수 없다 (새로 만든다) | [FAQ][s-faq] |

mstorefront 안의 변환 중 Model→Data가 아닌 것(예: 화면 Form과의 변환)은 위 근거에 해당하지 않으므로 항목마다 판단한다.

---

## 2. mfacade는 mocc의 extensioninfo.xml에 requires-extension으로 추가하면 되나?

### 결론

**맞다.** 다른 엑스텐션에 의존할 때는 `extensioninfo.xml`의 `<extension>` 아래에 `<requires-extension>`을 추가한다. ([Extension Dependencies][s-dep])

```xml
<requires-extension name="mfacade"/>
```

### mocc에서 쓸 수 있는 것과 없는 것

| mfacade 안의 위치 | mocc에서 쓸 수 있나 | 근거 |
|---|---|---|
| coremodule 부분 (`src/`의 클래스, `resources/`) | **쓸 수 있다.** 의존하는 엑스텐션은 상대의 coremodule의 소스와 리소스에 접근할 수 있다 | [Extension Dependencies][s-dep] |
| core 컨텍스트에 등록된 Bean (Facade, Populator 등) | **쓸 수 있다.** 웹 애플리케이션 컨텍스트는 글로벌(core) 컨텍스트를 부모로 가진다 | [HybrisContextLoaderListener][s-ctx] |
| `web/src`의 클래스 (webmodule 부분) | **쓸 수 없다.** webmodule의 클래스는 그 엑스텐션의 웹 애플리케이션에서만 접근할 수 있다 | [Extension Dependencies][s-dep] |
| `acceleratoraddon/web` 아래의 Spring 설정 | **로드되지 않는다.** `commercewebservices`가 import하는 것은 `resources/occ/v2/<*occ>/web/spring/*-web-spring.xml`뿐이다. 필요한 것은 mocc의 이 위치로 옮긴다 | [OCC Extension][s-occext] |

---

## 3. mocc에 `<coremodule>` 태그를 붙여야 하나?

### SAP 공식 문서에서 확인된 것

- `extensioninfo.xml`은 엑스텐션이 의존하는 엑스텐션과, 엑스텐션이 가진 모듈을 선언하는 파일이다. ([Extension Configurations][s-extconf])
- coremodule은 `items.xml`, manager 클래스, JaLo·ServiceLayer 클래스, JUnit 테스트를 담는 모듈이다. ([Extension Configurations][s-extconf], [extensioninfo.xsd][s-xsd])

따라서 **mocc에 `resources/mocc-items.xml`로 타입이나 속성을 정의한다면 coremodule이 필요하다.**

그 밖의 경우(Controller, WsDTO, Spring 설정만 있는 경우 등)에 coremodule이 필요한지는 공식 문서에서 근거를 찾지 못했으므로 여기서는 판단하지 않는다.

---

## 정리

| 질문 | 답 |
|---|---|
| mstorefront | Accelerator에서 직접 마이그레이션하는 방법은 없다. 커스텀 기능은 API(mocc), 화면과 CMS 컴포넌트는 Angular로 새로 만든다. Data 객체와 Populator는 Facade 레이어(mfacade)에 둔다. Accelerator와의 동시 운영은 권장되지 않는다 |
| mfacade | `requires-extension`으로 추가하면 된다. mfacade의 coremodule 부분과 core 컨텍스트의 Bean은 쓸 수 있고, `web/src`와 `acceleratoraddon/web`의 Spring 설정은 쓸 수 없다 |
| coremodule | mocc에 items.xml을 둘 때는 필요하다. 그 밖의 경우는 근거 미확인 |

## 관련 문서

- [composable-storefront-required-extensions.md](../occ_api/composable-storefront-required-extensions.md): 커스텀 OCC 엑스텐션(mocc) 생성 방법

## 출처

[s-faq]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/36e63775a06d460c8f7ceb2368e96a13.html
[s-occext]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8ef2d8d7baf1443dbed3affb49606adf.html
[s-convpop]: https://help.sap.com/docs/SAP_COMMERCE/9d346683b0084da2938be8a285c0c27a/8b937ff886691014815fcd31ff1de47a.html
[s-dep]: https://help.sap.com/docs/SAP_COMMERCE/b490bb4e85bc42a7aa09d513d0bcb18e/8bbf3a9d86691014aa4189bf3ac0eb88.html
[s-ctx]: https://help.sap.com/doc/9fef7037b3304324b8891e84f19f2bf3/2105/en-us/de/hybris/platform/spring/HybrisContextLoaderListener.html
[s-extconf]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/20125f0eca6340dba918bda360e3cdfa/8bbf6b5e86691014ad49fd1bc0172e5c.html
[s-xsd]: https://help.sap.com/doc/cb16fb8fc9af43bd915b2adfeb7d33d9/2211.8/en-US/de/hybris/platform/core/resources/extensioninfo-xsd.html

- [Composable Storefront FAQ (SAP Help)][s-faq]
- [Creating an OCC Extension for OCC Web Services (SAP Help, 2211)][s-occext]
- [Converters and Populators (SAP Help)][s-convpop]
- [Extension Dependencies (SAP Help)][s-dep]
- [HybrisContextLoaderListener javadoc (SAP Help, 2105)][s-ctx]
- [Extension Configurations (SAP Help)][s-extconf]
- [extensioninfo.xsd XML Schema Documentation (SAP Help, 2211)][s-xsd]
