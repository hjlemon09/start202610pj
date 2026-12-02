# SAP Commerce 2211-jdk21 컨트롤러 아키텍처·구성·유형 조사

- 조사일: 2026-12-02
- 목적: SAP Commerce 2211-jdk21에서 제공하는 컨트롤러를 전수 분석하기 전에 사용할 공식 자료와 분류 기준 확보
- 조사 대상 자료: SAP Help Portal, SAP 공식 Javadoc·REST API 문서·API 호환성 보고서, SAP Knowledge Base Article 공개 미리보기, SAP Community의 SAP 작성 블로그와 Q&A
- 결과의 성격: **자료 조사와 분석 기준 제안**. 특정 설치 ZIP의 모든 컨트롤러 클래스·핸들러를 실제로 추출한 전수 목록은 아님
- 버전 범위: 2211-jdk21을 기준으로 하되, 구조 설명에 사용한 기존 2211·2205·이전 버전 Javadoc은 구분해서 표시
- 미확정 사항: 실제 사용할 `2211-jdk21.x` 업데이트 번호, 추가 제품 팩, 실제 활성 엑스텐션 및 커스텀 코드의 전체 구현

## 1. 조사 결론

**컨트롤러의 아키텍처·구성·특징을 설명하는 SAP 공식 자료는 있다.** 다만, 이번 조사에서는 **2211-jdk21의 모든 컨트롤러를 하나의 공통 상속 구조와 공식 유형 목록으로 통합한 단일 문서는 확인하지 못했다.** Accelerator, OCC, CMS·SmartEdit API, Backoffice, HAC 등의 개별 아키텍처·개발 가이드와 클래스 문서를 조합해야 한다.

공식 자료에서 특히 중요한 차이는 다음과 같다.

1. **Accelerator 페이지·CMS 컴포넌트 컨트롤러:** Spring MVC 기반의 화면 및 조각 렌더링 계층이다. [R01][r01] [R02][r02] [R03][r03]
2. **OCC·그 밖의 Web Services 컨트롤러:** HTTP API 계층이다. OCC와 CMS 관리·미리보기 API를 사용 목적·소유 엑스텐션·Web 컨텍스트로 구분한다. [R06][r06] [R07][r07] [R08][r08]
3. **Backoffice Widget Controller:** ZK/CockpitNG 위젯의 UI 이벤트와 위젯 소켓을 처리한다. Spring MVC의 URL 컨트롤러와 같은 유형으로 합치면 안 된다. [R14][r14] [R15][r15]
4. **HAC 컨트롤러:** 관리 웹앱의 HTTP 컨트롤러이다. 고객용 Storefront 컨트롤러와 목적·권한·배포 위치를 구분한다. [R17][r17] [R18][r18]
5. **Controller라는 이름이 붙은 내부 제어 클래스:** 이름만으로 HTTP·UI 컨트롤러로 판정할 수 없다. 예를 들어 Region Cache의 Controller와 HAC의 CacheController는 서로 다른 역할이다. [R18][r18] [R19][r19]

또한 **한 클래스 안에 화면 반환, 폼 처리, JSON 응답, 파일 다운로드가 섞일 수 있다.** 따라서 클래스의 계열을 기록한 뒤 **핸들러 메서드 단위로 입력·출력·보안·상태를 분류**해야 한다. [R11][r11]

이 문서의 분류표는 공식 자료를 종합한 **조사용 분류 제안**이다. SAP가 아래 코드나 분류 개수를 공식 표준으로 정의했다는 의미는 아니다.

## 2. 먼저 읽을 공식 자료

| 우선순위 | 자료 | 확인할 내용 | 버전·사용 범위 |
|---|---|---|---|
| 1 | [Update Release 2211-jdk21.1][r20] | JDK 21·Spring 6 전환, OAuth 교체, deprecated cockpit 확장 제거 | JDK 21 트랙의 출발점 |
| 2 | [Upgrading to 2211-jdk21.1][r21] | Jakarta 전환과 실제 Controller 반환형 변경 | JDK 21 적용 시 직접 대조 |
| 3 | [Resolving DispatcherServlet Exceptions During Server Startup][r22] | HandlerMapping·HandlerAdapter·메시지 변환기·경로 처리 | JDK 21/Spring 6 관련 MVC 설정 |
| 4 | [Functional Storefront Interaction][r02] | 페이지 컨트롤러, CMS 모델, 인터셉터, JSP view 연결 | Accelerator 2211 구조 |
| 5 | [Use WCMS Components][r03] | CMS 컴포넌트 컨트롤러와 기본 렌더링 | 2205 구조 설명 자료 |
| 6 | [OCC Extension-Based Architecture][r06] / [Common Pitfalls in Transition to New OCC Extensions][r07] | OCC 컨트롤러의 위치·공통부·Web 컨텍스트·확장 제약 | OCC 2211 구조 |
| 7 | [Creating a Widget][r14] / [Testing a Widget][r15] | Backoffice controller·ZUL·definition.xml·UI/소켓 이벤트 | Backoffice 2211 구조 |
| 8 | [Adding Functionality to Administration Console][r17] | HAC의 탭·URL·controller와 확장 패키징 | HAC 2211 구조 |
| 9 | [JavaDocs][r23] / [API Documentation for 2211-jdk21 Updates][r24] | Java 클래스 문서와 HTTP API 계약을 구분해 확인 | JavaDocs와 REST 문서는 별도 자료 |

### 2.1 Javadoc의 버전 해석

이번에 확인한 SAP Commerce 전체 모듈 JavaDocs 안내에는 `2211.0`, `2211.4`, `2211.8`, `2211.12` 자료가 노출되어 있었다. **URL에 2211이 있다는 이유만으로 JDK 21 전용 Javadoc이라고 표시해서는 안 된다.** 이 조사에서 사용한 Accelerator·OCC 클래스 Javadoc 중에는 `javax.servlet` 시그니처가 있는 기존 자료가 있다. [R23][r23]

한편 **JDK 21 REST API 문서 목록**은 별도로 존재한다. 이것은 endpoint·HTTP 메서드·입출력 계약의 근거이며, Java 상속 구조나 모든 내부 클래스의 Javadoc을 대신하지 않는다. [R24][r24]

정확히 JDK 21 트랙인 근거로는 업데이트 가이드와 `2211-jdk21.9` API 호환성 보고서를 함께 사용한다. 호환성 보고서는 변경 비교 자료이므로 **검색되지 않는 클래스가 삭제되었다거나 존재하지 않는다는 증거가 되지 않는다.** [R20][r20] [R21][r21] [R25][r25]

## 3. 공통 아키텍처와 구성

### 3.1 Spring MVC 계열

Accelerator의 공식 시스템 아키텍처는 presentation layer에 Servlet/Filter/DispatcherServlet, Spring MVC Controller/Interceptor, JSP/JSTL view를 구분한다. 일반적인 역할 흐름은 다음처럼 이해할 수 있다. [R01][r01]

`HTTP 요청 → Filter/보안 계층 → DispatcherServlet·HandlerMapping → Controller 핸들러 → Facade/Service → view 또는 HTTP body`

이 흐름은 역할 관계를 정리한 것이며 모든 엑스텐션의 요청 처리 경로가 동일하다는 뜻은 아니다. 예외 처리, redirect, 파일 전송, 프로토콜 전용 처리는 별도로 확인한다.

컨트롤러를 찾을 때는 클래스 선언뿐 아니라 다음 구성을 함께 보아야 한다.

| 구성 요소 | 확인 목적 |
|---|---|
| `web.xml`과 WebApp 설정 | 어느 웹앱·Servlet이 요청을 받는지 확인 |
| Web Spring 설정·component scan | 클래스가 실제 해당 컨텍스트에 등록되는지 확인 |
| HandlerMapping·클래스/메서드 mapping | URL·HTTP 메서드·params·headers·consumes·produces 조건 확인 |
| superclass·interface·상속된 핸들러 | 추상 공통 기능과 실제 처리 메서드 구분 |
| Facade·Service 주입 | presentation 처리와 업무 로직의 연결 확인 |
| HandlerAdapter·메시지 변환기·ViewResolver | 반환값이 HTTP body인지, view 이름인지, 어떤 표현으로 변환되는지 확인 |
| Filter·Interceptor·Advice·예외 처리 | 핸들러 앞뒤에 실행되는 보안·공통 처리 확인 |

위 확인표는 공식 Spring/MVC 구성 설명을 바탕으로 한 조사 기준이다. JDK 21 관련 가이드는 `RequestMappingHandlerMapping`, `RequestMappingHandlerAdapter` 및 Resource/XML/JSON 변환기 설정을 구체적으로 다룬다. [R05][r05] [R22][r22]

### 3.2 ApplicationContext와 소유 WebApp

SAP의 Spring 가이드는 Global, tenant의 Core, Web ApplicationContext와 DispatcherServlet 컨텍스트를 설명한다. Web 컨텍스트는 상위 서비스 Bean을 이용할 수 있지만, 별도 웹앱끼리 같은 컨텍스트라고 가정하면 안 된다. [R05][r05]

따라서 다음을 구분해 기록한다.

- 클래스가 들어 있는 엑스텐션과 **실제로 컨트롤러가 등록되는 웹앱**.
- Core Spring Bean과 Web Spring Bean.
- 실제로 등록된 concrete controller와 공통 abstract base class.
- 소스에 존재하는 클래스와 현재 활성 엑스텐션·component scan에 포함된 클래스.

특히 새 OCC 엑스텐션의 controller는 자신의 `src`에 있어도 `commercewebservices`의 Web Spring 컨텍스트로 통합될 수 있다. **파일이 `web/src`에 없다는 이유로 HTTP 컨트롤러 후보에서 제외하면 안 된다.** [R06][r06] [R07][r07]

## 4. 유형별 분석 기준

아래 표의 분류는 상호 배타적인 공식 상속 트리가 아니다. **기반 프레임워크·담당 기능·응답 방식·확장 방식은 서로 다른 축**이므로 한 클래스에 여러 특성이 붙을 수 있다.

| 조사 분류 | 주요 구조·구성 | 특징 | 핵심 근거 |
|---|---|---|---|
| Accelerator 페이지 처리 | Spring MVC, `AbstractPageController` 계열, Model·view·redirect | 전체 페이지 및 CMS page model과 연결. 폼·Ajax·다운로드 핸들러가 같은 클래스에 있을 수 있음 | [R02][r02] [R10][r10] [R11][r11] |
| Accelerator CMS 컴포넌트 처리 | `AbstractCMSComponentController` 직·간접 계열, `fillModel`·`getView` | CMS 컴포넌트 조각을 렌더링. 컴포넌트마다 전용 controller가 반드시 필요한 것은 아님 | [R03][r03] [R12][r12] |
| Accelerator AddOn 기반 확장 | AddOn의 Java·Spring·JSP 리소스를 대상 Storefront에 결합 | **배치·확장 방식**이며 REST·페이지·CMS와 동등한 단일 응답 유형이 아님 | [R04][r04] [R13][r13] |
| OCC 커머스 API 처리 | `commercewebservices`와 `*occ` 확장, request mapping·WsDTO·공통 controller/helper | 외부 클라이언트가 사용하는 커머스 API. B2B·CMS 등은 소유 기능도 추가 분류 | [R06][r06] [R07][r07] [R08][r08] |
| CMS 관리·미리보기·그 밖의 도구 API | `cmswebservices`, `previewwebservices`, `personalizationwebservices` 등 | JSON API라도 고객용 OCC와 목적·보안·경로가 다름. 관리·편집 도구의 백엔드 포함 | [R08][r08] [R09][r09] [R21][r21] [R24][r24] |
| HAC 관리 HTTP 처리 | HAC WebApp, 탭·subtab·Spring MVC controller | 관리 화면 및 관리용 Ajax API. 고객 Storefront 전환 대상과 별도로 관리 | [R17][r17] [R18][r18] |
| 외부 callback·통합 HTTP 처리 | 호출 상대·프로토콜·callback URL·응답 계약으로 판정 | 반환값이 페이지여도 사람이 사용하는 화면이 아닐 수 있음. 프런트 이행만으로 제거 판단 금지 | [R26][r26] |
| Backoffice Widget UI 처리 | CockpitNG/ZK, controller·ZUL·widget definition, UI/소켓 이벤트 | HTTP URL 핸들러가 아닌 위젯 제어 역할. 위젯 상태와 출력 소켓을 포함 | [R14][r14] [R15][r15] [R16][r16] |
| 인증·인가 프로토콜 진입점 | Spring Authorization Server·Resource Server·보안 Filter/configuration | endpoint 전체가 업무 `*Controller` 클래스로 구현된다고 가정하지 않음. 실제 Filter와 controller의 경계 확인 | [R27][r27] |
| 비 HTTP 내부 제어 클래스 | 예: Region Cache의 `CacheController` | 이름 검색에 잡혀도 presentation controller가 아닐 수 있음. FQCN·interface·호출 관계로 구별 | [R19][r19] |

다음은 대표 기반 클래스의 **식별 예시**이다. 짧은 이름이 같더라도 서로 다른 패키지를 하나의 공통 기반으로 합치지 않는다.

| 대표 클래스 FQCN | 구조에서의 위치 | 확인 범위 |
|---|---|---|
| `de.hybris.platform.acceleratorstorefrontcommons.controllers.pages.AbstractPageController` | Accelerator 페이지 공통 처리 | 기존 2211.4 Javadoc. CMS 모델·view 선택 등의 구조 예시 [R10][r10] |
| `de.hybris.platform.acceleratorstorefrontcommons.controllers.cms.AbstractCMSComponentController` | CMS 컴포넌트 처리 기반 | 기존 2211.4 Javadoc. `fillModel`·`getView` 등의 구조 예시 [R12][r12] |
| `de.hybris.platform.commercewebservices.core.v2.controller.BaseController` | OCC 공통 처리 | 기존 2211.8 Javadoc. `Object`를 상속하며 DataMapper·검증·오류 DTO·pagination 공통부 제공 [R34][r34] |
| `com.hybris.cockpitng.util.DefaultWidgetController` | Backoffice 위젯 기반 | 2211 Help의 controller 구현 예시. 정확 JDK 21 시그니처 전수 검증은 별도 [R14][r14] |
| `de.hybris.platform.hac.controller.monitoring.CacheController` | HAC 캐시 관리 HTTP 처리 | 기존 2211.8 Javadoc. 관리 view와 데이터 응답 혼합 [R18][r18] |
| `de.hybris.platform.regioncache.CacheController` | 내부 Region Cache 제어 | 기존 2211.4의 RegionCacheAdapter 설명에서 참조하는 내부 제어 역할 [R19][r19] |

### 4.1 Accelerator 페이지·폼·Ajax·파일 처리

공식 Functional Storefront Interaction은 `AbstractPageController`, `storeCmsPageInModel`, CMS 관련 인터셉터와 JSP view의 연결을 설명한다. 이는 페이지 controller 계열의 핵심 자료이다. [R02][r02]

그러나 **페이지 controller = JSP만 반환하는 클래스**라는 규칙은 성립하지 않는다. 기존 2211의 `CartPageController` Javadoc에서 다음과 같은 서로 다른 핸들러를 확인할 수 있다. [R11][r11]

| 예시 핸들러 | 관찰되는 형태 | 조사 시 구분 |
|---|---|---|
| `showCart` | GET, Model, String 반환 | 화면 조회 |
| `updateCartQuantities` | POST, 폼·검증·BindingResult | 입력 처리·업무 명령 |
| `updateCartQuantitiesMultiD` | POST, `@ResponseBody`, CartData 반환 | UI 보조 데이터 응답 |
| `exportCsvFile` | `text/csv` 관련 다운로드 | 파일 응답 |

이 표는 **기존 2211 Javadoc에서 확인한 혼합 구조의 예시**이며 JDK 21의 해당 메서드 서명이 모두 동일하다고 보증하는 표는 아니다. 실제 대상 패치의 소스·바이트코드로 대조한다.

### 4.2 CMS 컴포넌트 처리

SAP의 Use WCMS Components는 CMS controller의 기반 클래스, 전용 controller의 명명, 기본 `DefaultCMSComponentController` 사용을 설명한다. `AbstractCMSComponentController` Javadoc은 모델 구성과 view 선택에 사용할 메서드를 보여 준다. [R03][r03] [R12][r12]

분석에서는 다음 세 경우를 구분한다.

1. 전용 CMS 컴포넌트 controller가 존재하는 경우.
2. 기본·범용 controller를 사용하는 경우.
3. renderer·JSP include 등 다른 렌더링 구성을 사용하는 경우.

세 번째 경우도 SAP의 AddOn 지원 문서에서 설명된다. 따라서 **CMS 컴포넌트 타입 하나당 전용 Controller 클래스 하나가 반드시 존재한다는 전제는 두지 않는다.** [R13][r13]

### 4.3 OCC와 그 밖의 REST API

OCC는 커머스 기능을 HTTP API로 제공하는 계층이다. 새 OCC 확장과 구형 AddOn 방식의 소스 배치·Web 컨텍스트·접근 가능한 클래스 범위는 다르므로, SAP의 OCC 아키텍처와 Common Pitfalls 문서를 함께 읽는다. [R06][r06] [R07][r07]

분류 시 특히 다음을 주의한다.

- `@RestController`만 검색하면 충분하다고 가정하지 않는다. SAP API 예제에는 `@Controller`와 `@ResponseBody` 조합도 있다.
- JSON을 반환한다는 이유만으로 OCC라고 판정하지 않는다. `cmswebservices`·미리보기·HAC·기타 관리 API도 별도 목적의 HTTP API이다.
- 공통 `BaseController`라는 짧은 이름만으로 한 계열로 합치지 않는다. 패키지와 소유 엑스텐션을 기록한다.
- DTO·mapping·validation·예외 처리와 facade 호출을 함께 분석한다. API 계약과 실제 비즈니스 구현은 서로 다른 확인 항목이다.

이는 OCC·WCMS 문서와 JDK 21 업데이트의 실제 controller 변경을 종합한 조사 기준이다. [R07][r07] [R08][r08] [R09][r09] [R21][r21]

SAP의 WsDTO 개념 문서는 Commerce의 내부 data object와 API 경계를 분리하고 응답 필드셋을 사용하는 구조를 설명한다. 기존 OCC `BaseController` Javadoc도 DataMapper·검증·오류 DTO·pagination 관련 공통 기능을 보여 준다. 따라서 **모든 controller가 동일한 AbstractController를 상속한다거나 ServiceLayer Model을 그대로 반환한다는 식으로 일반화하지 않는다.** 두 자료는 각각 2205 개념 자료와 기존 2211.8 클래스 문서이며 JDK 21의 정확한 전체 시그니처를 입증하는 자료는 아니다. [R34][r34] [R35][r35]

SmartEdit의 Java/Spring 백엔드는 `cmswebservices`, `cmssmarteditwebservices`, `smarteditwebservices` 등으로 구성된다. Angular 편집 UI 코드와 이 백엔드 controller들을 별도 집합으로 관리한다. [R36][r36]

### 4.4 Backoffice 위젯 controller

SAP의 Creating a Widget은 `DefaultWidgetController` 상속, ZUL view, `definition.xml`의 controller 지정, `@ViewEvent` 사용을 설명한다. Testing a Widget은 `@SocketEvent`, `sendOutput`, 위젯 모델과 테스트 계약을 보여 준다. [R14][r14] [R15][r15]

`@SocketEvent`의 소켓은 이 문맥에서 **위젯 간 데이터 연결점**이다. 이를 보고 일반적인 WebSocket/STOMP endpoint라고 분류해서는 안 된다.

Application event를 cockpit event로 전달해 `@GlobalCockpitEvent`로 처리하는 구조도 별도 자료가 있다. 따라서 Backoffice 분석에서는 URL 대신 **UI 이벤트·입력 소켓·글로벌 이벤트·출력 소켓**이 주요 진입·출력 항목이다. [R16][r16]

구형 Javadoc에는 MVC/Composer 기반과 MVVM 관련 클래스도 있다. 이번에는 JDK 21 전용 Backoffice Javadoc 루트를 확보하지 못했으므로, 정확한 superclass·interface·scope의 전수 확정은 실제 JDK 21 라이브러리로 수행해야 한다. 본 문서는 과거 Composer 상속 트리를 JDK 21의 확정 구현으로 복사하지 않는다.

### 4.5 HAC와 같은 이름의 비 HTTP Controller

HAC 확장 공식 가이드는 controller·JSP·리소스를 HAC에 결합하고 탭·URL에 연결하는 구조를 설명한다. 기존 `hac.controller.monitoring.CacheController` Javadoc에는 view 이름을 반환하는 메서드와 `@ResponseBody` 데이터 메서드가 함께 있다. [R17][r17] [R18][r18]

반면 `de.hybris.platform.regioncache.CacheController`는 캐시 동작을 제어하는 내부 계층이다. 같은 `CacheController`라는 이름이 있어도 역할이 다르다. **짧은 클래스명·파일명은 유형 판정의 충분조건이 아니다.** [R19][r19]

### 4.6 인증·통합 요청과 분석 경계

JDK 21에서는 구형 OAuth 구현이 새 Authorization Server·Resource Server 구성으로 대체된다. 토큰 발급·검증 경로를 일반 업무 controller 목록만으로 설명하려고 하지 말고, 프로토콜 endpoint와 보안 Filter/configuration을 별도 추적한다. [R27][r27]

결제의 SOP response·merchant callback 등은 외부 시스템이 호출하는 HTTP 계약이다. Storefront와 같은 repository에 있어도 UI 페이지와 동일한 이행 규칙을 적용하면 안 된다. [R26][r26]

Integration API도 OCC와 목적이 다르다. SAP는 Integration Objects 기반 데이터 통합을 설명하면서, Storefront용 표준 REST API는 OCC 자료를 보도록 안내한다. 따라서 **모든 HTTP API를 OCC controller 계열로 합치거나, 모든 endpoint가 `*Controller.java`와 일대일 대응한다고 가정하지 않는다.** [R28][r28]

## 5. JDK 21에서 직접 확인할 변화

| 항목 | 공식 자료에서 확인한 내용 | 분석에 미치는 영향 |
|---|---|---|
| 프레임워크 | 2211-jdk21.1에서 Java 21·Spring 6으로 전환 | 기존 2211 Javadoc·예제와 현재 코드를 구분 |
| Jakarta 관련 변경 | 업그레이드 가이드가 `javax.annotation`에서 `jakarta.annotation` 전환 등을 명시 | import·주입·생명주기 annotation을 실제 패치 기준으로 점검. 모든 `javax.*` 패키지를 무차별 치환한다는 뜻은 아님 |
| Controller 반환 계약 | `PreviewController.updatePreviewTicket`이 `ResponseEntity<PreviewTicketWsDTO>`로 변경, personalization Web Services API 반환값도 ResponseEntity로 감쌈 | DTO 이름만 비교하지 말고 wrapper·status·headers와 메서드 서명을 함께 비교 |
| MVC 경로·변환기 | Spring 6 호환 가이드에 HandlerMapping·HandlerAdapter·AntPathMatcher 관련 조정 안내 | 클래스·annotation 존재뿐 아니라 실제 mapping 선택·view/body 변환을 검증 |
| OAuth | 기존 구현 대체 및 지원 flow 변경 | 토큰 관련 클래스를 구형 컨트롤러 상속 구조로만 추적하지 않음 |
| 구형 Cockpit | deprecated cockpit-related extensions 제거 | 과거 `de.hybris.platform.cockpit`와 Backoffice `com.hybris.cockpitng`를 구분 |

근거: [R20][r20] [R21][r21] [R22][r22] [R27][r27]

위 MVC 호환 문서를 **모든 WebApp에 같은 XML을 일괄 적용하라는 지침으로 해석하지 않는다.** 문서가 지정한 대상과 오류 조건에 맞춰 적용한다.

또한 Accelerator UI의 deprecated 상태와 실제 제거 여부는 별개다. SAP의 최신 확인 자료는 **2026-06-25 개정에서 Accelerator UI template의 제거 예정일이 더 이상 없다고 명시**한다. 과거 문서의 2027 제거 계획을 현재의 확정 일정으로 복사하지 않는다. 이 수명주기 정보가 모든 백엔드 커머스 기능의 폐기를 의미하는 것도 아니다. [R29][r29]

## 6. Q&A·SAP for Me/KBA·블로그에서 찾은 보조 자료

공식 Help와 클래스 문서를 주 근거로 사용하고, 아래 자료는 실제 장애·검토 지점을 파악하는 보조 자료로 사용한다.

| 종류 | 자료 | 직접 확인한 범위 | 사용 시 한계 |
|---|---|---|---|
| SAP KBA 공개 미리보기 | [3658618 — Framework Upgrade Guide, Release 2211-jdk21.1][r30] | JDK 21/Spring 프레임워크 업그레이드 자료의 존재와 공개 범위 | 로그인 이후 본문·Resolution을 읽었다고 주장하지 않음 |
| SAP KBA 공개 미리보기 | [3745892 — Cannot Access Login page post-upgrade to SAP Commerce Cloud 2211 for JDK21][r31] | JDK 21 업그레이드 후 로그인 JSP·404 증상과 대상 환경 | 특정 해결책의 전체 내용은 미확인. 증상만으로 원인을 단정하지 않음 |
| SAP 작성 블로그 영역 | [SAP CC JDK 21 Upgrade][r32] | MVC URL mapping, Spring Security, ApplicationContext, JSP binding 등에서 발생한 업그레이드 경험 | 경험 공유 글이며 단일 controller taxonomy나 모든 프로젝트의 표준 해결책이 아님 |
| Community Q&A | [SAP Commerce HAC extension not working after 2211 JDK 21 upgrade][r33] | HAC 확장의 404와 작성자의 mapping 조정 후속 답변 | 사용자 자신의 사례 보고. SAP 제품팀의 확정 가이드 또는 검증된 공통 해결책으로 표시하지 않음 |

SAP for Me에서 볼 수 있는 Note/KBA를 이용할 때는 공개 미리보기와 로그인 후 전체 문서를 구분해야 한다. 이번 조사에서는 인증된 SAP for Me 세션을 사용해 비공개 전체 문서를 읽지 않았다.

## 7. 모든 컨트롤러를 실제 분석할 때의 권장 분류표

### 7.1 클래스 단위와 핸들러 단위를 분리

| 분석 단위 | 권장 기록 항목 |
|---|---|
| 클래스 | 대상 제품·업데이트 버전, FQCN, 소유 엑스텐션, 실제 등록 WebApp/Widget, 표준·템플릿·AddOn·커스텀 여부, superclass·interface, abstract/concrete, 등록 근거, 활성 여부 |
| HTTP 핸들러 | 선언·상속 위치, 클래스/메서드 mapping, HTTP 메서드, params/headers/consumes/produces, 입력 binding·validation, 반환형과 body/view 처리, status/header, 보안·세션·호출 facade |
| Widget 핸들러 | widget ID, ZUL·definition.xml, ViewEvent/SocketEvent/GlobalCockpitEvent, 입력·출력 소켓, widget model·상태, 권한·서비스 호출 |
| 비 HTTP 내부 제어 | 실제 interface·호출자·제어 대상, HTTP/Widget 분류에서 제외한 근거 |

### 7.2 서로 다른 축으로 분류

| 축 | 분류 예시 |
|---|---|
| 기반 구조 | Spring MVC HTTP / CockpitNG·ZK Widget / 내부 제어 / 별도 프로토콜·미확정 |
| 역할 | 고객 화면 / 커머스 API / CMS 편집·미리보기 / 관리 / callback·통합 / 인증 |
| 핸들러 출력 | view / redirect·forward / DTO·JSON·XML / 파일·스트림 / 응답 상태·빈 body |
| 입력 | path·query / form / JSON·XML body / multipart / UI 이벤트·widget socket |
| 구성 방식 | 표준 WebApp / 템플릿 생성 / Accelerator AddOn / OCC 확장 / Widget definition |
| 상태·보안 | session·request·widget model 참조, 인증 주체, Filter·Interceptor, 메서드 보안 |
| 버전 근거 | 정확 JDK 21 패치에서 확인 / 일반 2211 설명 / 이전 버전 예시 / 미확정 |

이 분류는 SAP가 제공한 고정 enum이 아니라 본 조사에서 제안하는 분석 설계다. 예를 들어 **AddOn 여부와 JSON 응답 여부는 서로 다른 열**에 기록한다.

### 7.3 전수 조사 시 누락·오분류 방지

1. **분석 모수를 먼저 고정한다.** 배포 ZIP의 전체 제공 클래스, 선택 제품 팩까지 포함한 클래스, 현재 활성 엑스텐션의 클래스, 실제 등록 핸들러는 서로 다른 집합이다.
2. `*Controller.java`와 `@RestController` 검색만으로 끝내지 않는다. 상속된 메서드, `@Controller`·`@ResponseBody` 조합, Spring XML·widget definition 등록을 함께 확인한다.
3. abstract base class와 concrete bean을 구분한다. 공통 메서드가 있다는 사실만으로 실제 endpoint가 등록되는 것은 아니다.
4. 클래스·패키지명에 의한 임시 분류와 mapping·등록·실행 경로로 확인한 분류를 구분한다.
5. 구형 Cockpit controller, 현재 Backoffice Widget controller, Angular 프런트엔드의 UI 코드를 같은 Java controller 집합에 합치지 않는다.
6. API compatibility report·Javadoc·OpenAPI는 각각 비교 대상과 공개 범위가 다르다. 어느 하나만으로 클래스 전수 존재·비존재 또는 실제 활성 여부를 확정하지 않는다.
7. 최종 확정에는 해당 `2211-jdk21.x` 설치본의 소스/JAR, 활성 설정, Web/Widget 등록 구성과 필요 시 runtime handler mapping을 대조한다.

위 절은 전수 분석을 준비하기 위한 방법 제안이다. 이 조사에서 SAP 배포 ZIP 전체를 추출하거나 서버의 runtime mapping을 수집한 것은 아니다.

## 8. 현재 확정할 수 있는 것과 남은 것

**확정한 것:** 영역별 SAP 공식 아키텍처 자료가 존재하며, Spring MVC·OCC·Widget·HAC의 구조와 조사 기준을 구분할 수 있다. JDK 21의 controller 반환형·MVC 설정·OAuth·Cockpit 변화에 대한 직접 공식 근거도 확보했다.

**아직 확정하지 않은 것:** 특정 `2211-jdk21.x` ZIP에 들어 있는 모든 controller FQCN, 전체 상속 트리, 모든 handler signature, 실제 활성·배포 상태, 추가 제품 팩까지 포함한 완전한 분류 결과. 특히 기존 2211 또는 더 오래된 Javadoc의 시그니처를 JDK 21의 정확한 전체 구현으로 간주하지 않았다.

따라서 후속 전수 분석의 기준은 **공식 자료 기반의 다축 분류 + 정확한 배포본 검증**으로 잡는 것이 적절하다.

## 9. 출처 목록

각 제목은 원문 URL로 연결된다. R10~R12·R18·R19처럼 기존 2211 Javadoc인 자료는 구조 사례이며, 정확 JDK 21 전용 문서로 표시하지 않았다.

| ID | 자료 | 출처·적용 범위 |
|---|---|---|
| R01 | [System Architecture of SAP Commerce Accelerator][r01] | SAP Help, 2205 Accelerator 구조 |
| R02 | [Functional Storefront Interaction][r02] | SAP Help, 2211 Accelerator |
| R03 | [Use WCMS Components][r03] | SAP Help, 2205 CMS 개발 가이드 |
| R04 | [AddOn Concept][r04] | SAP Help, 2211 AddOn 구조 |
| R05 | [Spring Framework in SAP Commerce][r05] | SAP Help, 2205 Spring·컨텍스트 구조 설명 |
| R06 | [OCC Extension-Based Architecture][r06] | SAP Help, 2211 OCC |
| R07 | [Common Pitfalls in Transition to New OCC Extensions][r07] | SAP Help, 2211 OCC 이행·확장 |
| R08 | [Extensions and AddOns][r08] | SAP Help, 2211 엑스텐션 역할 일람 |
| R09 | [WCMS Module Architecture][r09] | SAP Help, 2211 CMS API 영역 |
| R10 | [AbstractPageController][r10] | SAP Javadoc, 기존 2211.4 |
| R11 | [CartPageController][r11] | SAP Javadoc, 기존 2211 |
| R12 | [AbstractCMSComponentController][r12] | SAP Javadoc, 기존 2211.4 |
| R13 | [addonsupport Extension][r13] | SAP Help, 2205 controller·renderer 지원 |
| R14 | [Creating a Widget][r14] | SAP Help, 2211 Backoffice |
| R15 | [Testing a Widget][r15] | SAP Help, 2211 Backoffice |
| R16 | [Registering Application Event Listener][r16] | SAP Help, 2211 Backoffice |
| R17 | [Adding Functionality to Administration Console][r17] | SAP Help, 2211 HAC |
| R18 | [HAC CacheController][r18] | SAP Javadoc, 기존 2211.8 |
| R19 | [RegionCacheAdapter][r19] | SAP Javadoc, 기존 2211.4. Region Cache의 CacheController 역할 확인 |
| R20 | [Update Release 2211-jdk21.1][r20] | SAP Help, JDK 21 업데이트 |
| R21 | [Upgrading to 2211-jdk21.1][r21] | SAP Help, JDK 21 Controller·Jakarta 변경 |
| R22 | [Resolving DispatcherServlet Exceptions During Server Startup][r22] | SAP Help, Spring 6 MVC 호환 조정 |
| R23 | [JavaDocs][r23] | SAP Help, 전체 모듈 JavaDocs 안내 |
| R24 | [API Documentation for 2211-jdk21 Updates][r24] | SAP Help, JDK 21 REST API 안내. Preview와 실제 적용 릴리스를 구분 |
| R25 | [API Compatibility Report 2211-jdk21.9][r25] | SAP 공식 Java API 비교 보고서. 전체 클래스 목록은 아님 |
| R26 | [Commerce Webservices API][r26] | SAP REST API, 2211 SOP·merchant callback 사례 |
| R27 | [Moving to the New OAuth Implementation][r27] | SAP Help, JDK 21 계열 새 인증 구조 |
| R28 | [Integration API Module][r28] | SAP Help, 2205 Integration API와 OCC 목적 구분 |
| R29 | [Deprecated Accelerator UIs][r29] | SAP What's New, 2026-06-25 개정된 상태 |
| R30 | [KBA 3658618][r30] | SAP KBA 공개 preview만 확인 |
| R31 | [KBA 3745892][r31] | SAP KBA 공개 preview만 확인 |
| R32 | [SAP CC JDK 21 Upgrade][r32] | SAP Community의 Blog Posts by SAP, 경험 공유 보조 자료 |
| R33 | [HAC extension not working after JDK 21 upgrade][r33] | SAP Community 사용자 Q&A, 보조 사례 |
| R34 | [OCC BaseController][r34] | SAP Javadoc, 기존 2211.8. JDK 21 전용 시그니처 근거 아님 |
| R35 | [WsDTO Concept][r35] | SAP Help, 2205 API 경계·응답 모델 개념 |
| R36 | [SmartEdit Related Modules][r36] | SAP Help, 2211 SmartEdit 프런트·백엔드 구분 |

[r01]: https://help.sap.com/docs/SAP_COMMERCE/4c33bf189ab9409e84e589295c36d96e/8af175d486691014b2b288856acd9bfc.html
[r02]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/7e47d40a176d48ba914b50957d003804/8adaa2e2866910149d37b2c3def5a933.html
[r03]: https://help.sap.com/docs/SAP_COMMERCE/129a68efcdaf43dc94243b57f9aba5ad/06250f8bbc204bd882399fd78a92d403.html
[r04]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/20125f0eca6340dba918bda360e3cdfa/8adc7ca3866910148ddfe860464f0fc4.html
[r05]: https://help.sap.com/docs/SAP_COMMERCE/d0224eca81e249cb821f2cdf45a82ace/8c63621986691014a7e0a18695d7d410.html
[r06]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/d46d19516961438f8939718e87ed787b.html?locale=en-US
[r07]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/106d919b1af34efe9e3744f841af11ec.html
[r08]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/8bc0c14886691014a0d4f274a720596f.html
[r09]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/4cf11877c72143419a948f06943c62d3.html
[r10]: https://help.sap.com/doc/789b8a6e1434444da824c2493c6faaa0/2211.4/en-us/de/hybris/platform/acceleratorstorefrontcommons/controllers/pages/AbstractPageController.html
[r11]: https://help.sap.com/doc/9fef7037b3304324b8891e84f19f2bf3/2211/en-US/de/hybris/platform/yacceleratorstorefront/controllers/pages/CartPageController.html
[r12]: https://help.sap.com/doc/789b8a6e1434444da824c2493c6faaa0/2211.4/en-us/de/hybris/platform/acceleratorstorefrontcommons/controllers/cms/AbstractCMSComponentController.html
[r13]: https://help.sap.com/docs/SAP_COMMERCE/4c33bf189ab9409e84e589295c36d96e/8abf96c9866910149fbeba7ee11df038.html
[r14]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/9b5366ff6eb34df5be29881ff55f97d2/8bd4366a86691014b818f8dd642790a8.html
[r15]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/9b5366ff6eb34df5be29881ff55f97d2/8be493da866910148e4f94bf4b9a6e51.html
[r16]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/9b5366ff6eb34df5be29881ff55f97d2/8c39570386691014a7d98113f9920a82.html?locale=en-US
[r17]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/9b5366ff6eb34df5be29881ff55f97d2/df4994dfb4464ede8ffe61366c9cff5b.html
[r18]: https://help.sap.com/doc/5981aa9b2c424a6cabec5906d38c7875/2211.8/en-US/de/hybris/platform/hac/controller/monitoring/CacheController.html
[r19]: https://help.sap.com/doc/789b8a6e1434444da824c2493c6faaa0/2211.4/en-us/de/hybris/platform/cache/impl/RegionCacheAdapter.html
[r20]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/75d4c3895cb346008545900bffe851ce/8ed937a519384600ae6105427e63466a.html
[r21]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/75d4c3895cb346008545900bffe851ce/bcb7ba6cf2f84ab89b136d496b188f17.html
[r22]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/75d4c3895cb346008545900bffe851ce/753b7169ecd64e3992ba974dfbe15ec2.html
[r23]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/179bbc9b35274d7ca784e46b3beb40b2.html
[r24]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/89dcf2f41a1d4de98b439b4da0968603.html
[r25]: https://help.sap.com/doc/47834fe02132408c967c2fc29eba8120/2211-jdk21.9/en-US/API_Compatibility_Report_2211-jdk21.9.html
[r26]: https://help.sap.com/doc/02b60a4c6e774a73aa55b15886d75016/2211/en-US/index.html
[r27]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/75d4c3895cb346008545900bffe851ce/d079f886cab647e5a0555e2cae8e4416.html
[r28]: https://help.sap.com/docs/PRODUCT_ID/50c996852b32456c96d3161a95544cdb/a369beb4497b44d08eb7f548147cae1d.html
[r29]: https://help.sap.com/docs/PRODUCTS/251a1313585a498eb998c2f974f4f338/2313d62178494d4aa0d26c2183a9bc26.html
[r30]: https://userapps.support.sap.com/sap/support/knowledge/en/3658618
[r31]: https://userapps.support.sap.com/sap/support/knowledge/en/3745892
[r32]: https://community.sap.com/t5/crm-and-cx-blog-posts-by-sap/sap-cc-jdk-21-upgrade/ba-p/14282138/page/2
[r33]: https://community.sap.com/t5/crm-and-cx-q-a/sap-commerce-hac-extension-not-working-after-2211-jdk-21-upgrade/qaq-p/14350969
[r34]: https://help.sap.com/doc/5981aa9b2c424a6cabec5906d38c7875/2211.8/en-US/de/hybris/platform/commercewebservices/core/v2/controller/BaseController.html
[r35]: https://help.sap.com/docs/SAP_COMMERCE/e5d7cec9064f453b84235dc582b886da/8c8b49a186691014aface4015d79a338.html
[r36]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/cfec965e5255481184e18a36aad4fa84.html?version=latest
