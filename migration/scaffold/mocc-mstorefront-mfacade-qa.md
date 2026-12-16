# mocc 생성 후 확인 사항: mstorefront, mfacade, coremodule

mocc(`yocc` 템플릿으로 만든 프로젝트용 OCC 엑스텐션)를 만들고 요청이 정상 동작하는 것을 확인한 뒤에 나온 질문 세 가지를 정리한다.

- mstorefront: Accelerator 시절의 storefront 엑스텐션
- mfacade: Accelerator 시절에 addon으로 mstorefront에 설치해 쓰던 Facade 엑스텐션

---

## 1. mstorefront는 완전히 버려지나? 남은 것은 mocc로 옮기면 되나?

### 결론

- **Composable Storefront로 완전히 전환하면 mstorefront는 `localextensions.xml`에서 빠진다.** 화면은 Angular(Spartacus)가 맡고, 백엔드는 `commercewebservices`와 OCC 엑스텐션(mocc)이 맡기 때문에 JSP 기반 storefront는 할 일이 없어진다.
- 전환하는 동안에는 둘을 함께 띄워 두고 비교해도 된다.
- 다만 **"남은 것을 전부 mocc로 옮긴다"는 방향은 권하지 않는다.** 레이어별로 나눠서 옮긴다.

### 옮길 곳

| mstorefront 안의 것 | 옮길 곳 |
|---|---|
| Controller 안의 업무 로직 (계산, 판정, DB 조회) | Service/DAO는 core 엑스텐션, Facade는 mfacade |
| Model을 Data 객체로 바꾸는 Converter·Populator와 Data 객체 정의 | mfacade (Facade 레이어) |
| 외부에 공개하는 엔드포인트 (REST Controller, WsDTO, 필드 매핑, 입력 검증) | **mocc** |
| JSP, tag, JS, CSS, 화면 흐름 | Angular (Spartacus) |
| Form Validator | 서버 검증은 mocc의 Validator, 입력 중 검증은 Angular 쪽 |
| 웹 컨텍스트 Filter나 Interceptor (세션, 쿠키, SSO, 리다이렉트 등) | 항목마다 판단한다. OCC 쪽 Filter로 옮기거나, Angular로 옮기거나, 불필요해지거나 |

Data 객체와 Converter·Populator를 Facade 레이어에 두는 근거는 SAP 공식 문서 [Converters and Populators][s-convpop]에 있다.

- Data 객체는 Model 등 Service Layer 객체로부터 Converter와 Populator로 만들어진다.
- Facade는 항상 Converter로 Data 객체를 만들고, Populator로 내용을 채운다.
- Data 객체는 엑스텐션의 `beans.xml`에 정의한다.

따라서 프로젝트의 Facade 엑스텐션인 mfacade에 둔다. 단, mstorefront에 있는 변환 중 Model→Data가 아닌 것(예: 화면 Form과의 변환)은 이 근거에 해당하지 않으므로 항목마다 판단한다.

### 원칙: mocc는 얇게

mocc는 "요청을 받아 Facade를 호출하고 WsDTO로 바꿔 돌려주는 곳"까지만 맡긴다. 업무 로직이 mocc에 들어가면 나중에 다른 채널(Backoffice, 배치, 연계)에서 재사용하기 어려워진다.

### 놓치기 쉬운 것: 화면 이외의 역할

storefront에는 화면 말고도 다음과 같은 역할이 들어 있는 경우가 많다. 이런 것까지 목록에 넣어 두어야 전환한 뒤에 기능이 빠지지 않는다.

- sitemap이나 robots.txt 응답
- SEO용 URL 리다이렉트
- 쿠키 처리
- SSO 등의 Filter

---

## 2. mfacade는 mocc의 extensioninfo.xml에 requires-extension으로 추가하면 되나?

### 결론

**기본적으로는 맞다.** mocc의 `extensioninfo.xml`에 다음을 추가한다.

```xml
<requires-extension name="mfacade"/>
```

`localextensions.xml`에도 mfacade가 들어 있는지 확인한다.

### 단, addon 안에서 어느 부분에 있느냐에 따라 다르다

| mfacade 안의 위치 | mocc에서 쓸 수 있나 |
|---|---|
| `src/`의 클래스와 `resources/mfacade-spring.xml`의 Bean (Facade, Populator, Service) | **쓸 수 있다.** core 컨텍스트에 올라가므로 mocc의 Controller에서 그대로 주입할 수 있다 |
| `acceleratoraddon/web/` 아래의 것 (Controller, JSP, 웹용 spring 설정) | **쓸 수 없다.** addoninstall은 storefront에만 복사하기 때문에 OCC 쪽에는 로드되지 않는다. 필요한 것은 mocc로 옮긴다 |

### 추가 확인 사항

- mfacade의 `extensioninfo.xml`에 `addonsupport`나 `acceleratorstorefrontcommons` 같은 **storefront 계열 의존성**이 남아 있으면, mstorefront를 빼도 그 엑스텐션들이 계속 끌려 들어온다. 최종적으로는 mfacade를 **addon이 아닌 일반 엑스텐션**으로 정리하는 것이 깔끔하다. 즉 `acceleratoraddon` 폴더와 storefront 계열 의존성을 없앤다.
- Facade 안에서 `HttpServletRequest`나 세션, storefront 전용 클래스를 직접 쓰고 있다면 OCC에서는 그대로 동작하지 않을 수 있다.

---

## 3. mocc에 `<coremodule>` 태그를 붙여야 하나?

### SAP 공식 문서에서 확인된 것

- `extensioninfo.xml`은 엑스텐션이 의존하는 엑스텐션과, 엑스텐션이 가진 모듈을 선언하는 파일이다. ([Extension Configurations][s-extconf])
- coremodule은 `items.xml`, manager 클래스, JaLo·ServiceLayer 클래스, JUnit 테스트를 담는 모듈이다. ([Extension Configurations][s-extconf], [extensioninfo.xsd][s-xsd])

따라서 **mocc에 `resources/mocc-items.xml`로 타입이나 속성을 정의한다면 coremodule이 필요하다.**

그 밖의 경우(Controller, WsDTO, Spring 설정만 있는 경우 등)에 coremodule이 필요한지는 공식 문서에서 근거를 찾지 못했으므로 여기서는 판단하지 않는다.

### 권장 설계

mocc에는 items.xml을 두지 않는다. 역할은 다음처럼 나눈다.

- 타입 정의: core 엑스텐션
- Facade: mfacade
- API 레이어: mocc

이렇게 하면 1번의 "mocc는 얇게" 원칙과도 맞다.

---

## 정리

| 질문 | 답 |
|---|---|
| mstorefront | 최종적으로는 버린다. 남은 기능은 레이어별로 옮기고, mocc에는 API 부분만 둔다 |
| mfacade | `requires-extension`으로 추가하면 된다. 단, `src`와 core spring에 있는 것만 쓸 수 있고, `acceleratoraddon/web` 아래의 것은 옮겨야 한다 |
| coremodule | mocc에 items.xml을 둘 때는 필요하다(공식 문서). 그 밖의 경우는 근거 미확인. 타입 정의는 core 엑스텐션에 두는 것을 권장한다 |

## 관련 문서

- [composable-storefront-extensions.md](../occ_api/composable-storefront-extensions.md): 커스텀 OCC 엑스텐션(mocc) 생성 방법

## 출처

[s-extconf]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/20125f0eca6340dba918bda360e3cdfa/8bbf6b5e86691014ad49fd1bc0172e5c.html
[s-convpop]: https://help.sap.com/docs/SAP_COMMERCE/9d346683b0084da2938be8a285c0c27a/8b937ff886691014815fcd31ff1de47a.html
[s-xsd]: https://help.sap.com/doc/cb16fb8fc9af43bd915b2adfeb7d33d9/2211.8/en-US/de/hybris/platform/core/resources/extensioninfo-xsd.html

- [Extension Configurations (SAP Help)][s-extconf]
- [extensioninfo.xsd XML Schema Documentation (SAP Help, 2211)][s-xsd]
- [Converters and Populators (SAP Help)][s-convpop]
