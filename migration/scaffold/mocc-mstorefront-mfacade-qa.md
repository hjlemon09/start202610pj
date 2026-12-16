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
| 화면에 보낼 데이터 조립 (Data 객체, Populator) | mfacade |
| 외부에 공개하는 엔드포인트 (REST Controller, WsDTO, 필드 매핑, 입력 검증) | **mocc** |
| JSP, tag, JS, CSS, 화면 흐름 | Angular (Spartacus) |
| Form Validator | 서버 검증은 mocc의 Validator, 입력 중 검증은 Angular 쪽 |
| 웹 컨텍스트 Filter나 Interceptor (세션, 쿠키, SSO, 리다이렉트 등) | 항목마다 판단한다. OCC 쪽 Filter로 옮기거나, Angular로 옮기거나, 불필요해지거나 |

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

### 결론

**`yocc` 템플릿으로 extgen했다면 생성된 `extensioninfo.xml`을 그대로 두는 것이 원칙이다.** 이미 있으면 남기고, 없다고 해서 일부러 붙일 필요는 없다.

### coremodule이 필요해지는 경우

| mocc에 다음이 있다면 | coremodule |
|---|---|
| `resources/mocc-items.xml`로 새 타입이나 속성을 정의한다 | 필요 |
| `resources/mocc-spring.xml`에 core 컨텍스트용 Bean을 정의한다 | 필요 |
| Controller, WsDTO(`mocc-beans.xml`), 웹 spring 설정만 있다 | 보통 필요 없음 (템플릿 그대로) |

### 권장 설계

mocc에는 items.xml을 두지 않는다. 역할은 다음처럼 나눈다.

- 타입 정의: core 엑스텐션
- Facade: mfacade
- API 레이어: mocc

이렇게 하면 1번의 "mocc는 얇게" 원칙과도 맞다.

### 주의: OCC 엑스텐션의 웹 구조

OCC 엑스텐션은 자체 `<webmodule>`을 갖지 않고, `commercewebservices`의 웹 컨텍스트에 끼어 들어가는 구조다. `project.properties`에 다음과 같은 설정이 생성되어 있다.

```properties
mocc.additionalWebSpringConfigs.commercewebservices=...
```

이 줄을 지우거나 webmodule을 따로 추가하면 엔드포인트가 등록되지 않는다.

---

## 정리

| 질문 | 답 |
|---|---|
| mstorefront | 최종적으로는 버린다. 남은 기능은 레이어별로 옮기고, mocc에는 API 부분만 둔다 |
| mfacade | `requires-extension`으로 추가하면 된다. 단, `src`와 core spring에 있는 것만 쓸 수 있고, `acceleratoraddon/web` 아래의 것은 옮겨야 한다 |
| coremodule | 템플릿이 만든 그대로 둔다. items.xml이나 core Bean을 mocc에 둘 때만 필요하다 |

## 관련 문서

- [composable-storefront-extensions.md](../occ_api/composable-storefront-extensions.md): 커스텀 OCC 엑스텐션(mocc) 생성 방법
