# Accelerator → Composable Storefront 이행: Form·Validator 처리 가이드

- 작성일: 2026-12-08
- 목적: Accelerator storefront의 Form 클래스와 입력 체크(Bean Validation 어노테이션, Spring `Validator`, 컨트롤러 안의 체크)를 Composable Storefront(Spartacus)와 OCC 구성으로 옮기는 방법과 순서를 정한다.
- 대상: 현행 storefront(`mstorefront`), storefront에 복사되는 addon(`web/addonsrc/<addon>`, 원본은 `<addon>/acceleratoraddon/web/src`)과 그 Form이 상속하는 표준 Form(`acceleratorstorefrontcommons` 등)
- 문서 성격: **이행 방침과 작업 절차 제안**이다. 현행 Form과 Validator를 실제로 전수 추출한 결과가 아니다.
- 표기: **[확인]**은 아래 참고자료로 확인한 사실이다. **[추정]**은 SAP 표준 코드의 일반적인 구성에서 판단한 것이므로 실제 버전(2211-jdk21)의 소스로 확인해야 한다(10장 참고).

## 1. 결론 요약

1. **Form 클래스는 없어진다. 하지만 체크 규칙은 없어지지 않는다.** 규칙은 아래 두 곳으로 나뉘어 **다시 구현**된다. 어노테이션이 그대로 옮겨지는 것이 아니다.
   - **OCC(서버)**: 최종 체크다. 브라우저를 거치지 않고 API를 직접 호출하는 경우도 막아야 하므로 **반드시** 구현한다.
   - **Spartacus(Angular 폼)**: 사용자 편의를 위한 즉시 체크다. 서버 체크를 대신하지 않는다.
2. OCC 서버 체크는 **Spring `Validator` 구현 클래스 + XML 빈 + 컨트롤러에서 `validate(...)` 호출** 방식을 기본으로 한다. OCC 컨트롤러의 공통 부모 `BaseController`가 `validate(Object, String, org.springframework.validation.Validator)`를 제공한다. [확인][R01] SAP의 OCC 템플릿 샘플도 Spring `Validator` 구현이다. [확인][R02]
3. Bean Validation(`@Valid` + `@NotNull` 등)도 Spring MVC 기능이라 기술적으로는 쓸 수 있다. 다만 SAP 표준 OCC 코드의 주된 방식이 아니고 에러 응답 형식도 따로 맞춰야 하므로, 쓸지 말지는 프로젝트에서 **하나로 정해서 통일한다**(5.3 참고). "`@Valid`를 쓰지 말라"고 명시한 SAP 공식 문서는 찾지 못했다.
4. 작업은 **Form 단위가 아니라 화면(기능)과 OCC 엔드포인트 단위**로 한다. 표준 OCC 엔드포인트(회원가입, 주소, 비밀번호 변경 등)에는 이미 체크가 있으므로, 현행 체크와 표준 체크의 **차이만** 커스텀으로 추가한다.

## 2. 무엇이 없어지고 무엇이 남는가

| Accelerator 요소 | 이행 후 |
|---|---|
| Form 클래스(`XxxForm`, `@ModelAttribute`로 바인딩) | 없어진다. OCC 요청 바디는 **WsDTO**(`*-beans.xml`에서 생성)이고, 화면 쪽은 Angular의 `FormGroup`이다. |
| Form 필드의 어노테이션(`@NotNull`, `@Size`, `@Pattern` …) | 규칙만 남는다. OCC Validator와 Angular 검증기로 다시 구현한다. |
| storefront의 Spring `Validator`(`XxxFormValidator`) | Form이 아니라 **WsDTO를 대상으로** 하는 OCC Validator로 옮기거나, 표준 OCC Validator로 대체한다. |
| 컨트롤러 안의 직접 체크(`if (...) bindingResult.rejectValue(...)`) | OCC Validator 또는 facade/service로 옮긴다. 화면 흐름 때문에만 있던 체크는 Spartacus 쪽으로 간다. |
| `BindingResult`, `GlobalMessages`, JSP의 `<form:errors>` | OCC의 에러 응답(`ErrorListWsDTO`) [확인][R01]과 Spartacus의 화면 표시로 바뀐다. |
| 메시지 properties(`base_*.properties`의 `{general.required}` 같은 키) | Spartacus의 i18n 리소스와 OCC 에러 응답의 메시지로 나뉜다. |

## 3. 역할 분담 원칙

| 규칙의 종류 | OCC(서버) | Spartacus(화면) | 예 |
|---|---|---|---|
| 데이터 무결성·보안에 관한 규칙 | **필수** | 권장(같은 규칙) | 필수 항목, 길이, 형식, 허용값 |
| DB나 다른 데이터를 봐야 하는 규칙 | **필수** | 불가(서버 결과를 표시만 함) | 이메일 중복, 재고, 회원 상태 |
| 요청에 포함되지 않는 화면 전용 항목 | 불필요 | **필수** | 비밀번호 확인 입력과 일치, 화면의 단계 이동 조건 |
| 화면 기술 사정으로만 있던 체크 | 불필요 | 필요하면 | JSP 전용 hidden 값, Accelerator 화면 상태 |

- 같은 규칙이 서버와 화면 두 곳에 구현되므로, **규칙 목록(4.1의 인벤토리)을 하나의 기준으로 관리**하고 양쪽 구현을 그 목록에 대응시킨다.
- 약관 동의나 개인정보 동의처럼 **기록이 필요한 항목**은 화면 체크만으로 끝내지 않는다. 요청에 값을 넣고 서버에서도 체크한다.

## 4. 이행 절차

### 4.1 인벤토리 작성

현행 소스에서 아래 네 가지를 **모두** 모은다. 어노테이션만 보면 빠지는 규칙이 많다.

1. Form 필드와 getter의 검증 어노테이션과 그 속성(`message`, `min`, `max`, `regexp`, `groups`)
2. Form을 체크하는 Spring `Validator` 구현 클래스와 그 `validate()` 안의 `rejectValue` / `ValidationUtils.rejectIfEmpty...` (필드 이름과 에러 코드)
3. 컨트롤러 안에 직접 쓰인 체크 로직
4. 위 1~3에서 쓰는 메시지 키와 실제 문구(언어별)

추가로 확인할 것:

- **상속**: 현행 Form이 `acceleratorstorefrontcommons` 등의 표준 Form을 상속하면 부모 Form의 어노테이션과 부모 Validator의 규칙도 포함한다. 부모를 찾는 데는 [java-ancestor-analyzer][R05]를 쓸 수 있다.
- **addon 복사본**: `mstorefront/web/addonsrc/<addon>`의 Form과 Validator는 빌드 때 `<addon>/acceleratoraddon/web/src`에서 복사된 것이다. **원본 하나만** 인벤토리에 넣고 복사본은 중복으로 제외한다.
- **extension**: 규칙마다 소속 extension을 적는다. Form은 A extension에 있고 Validator는 B extension에 있는 경우, A가 B를 `requires-extension`으로 의존하는지도 적는다. 이행 후 OCC Validator를 어느 extension에 둘지 정할 때 쓴다.

인벤토리 열(권장):

| 열 | 내용 |
|---|---|
| `screen` | 화면 또는 기능(회원가입, 배송지 등록 …) |
| `extension` / `file_path` | 규칙이 선언된 extension과 파일 |
| `form_class` / `field` | Form 클래스와 필드 |
| `rule_source` | `ANNOTATION` / `VALIDATOR` / `CONTROLLER` |
| `rule` | `@Size(max=255)`, `rejectValue("email","register.email.invalid")` 등 원래 표현 |
| `message_key` / `message_ja` / `message_en` … | 메시지 키와 문구 |
| `occ_endpoint` | 이행 후 이 값을 받는 OCC 엔드포인트 |
| `wsdto_property` | 이행 후 WsDTO의 속성 이름(Form 필드 이름과 다를 수 있음) |
| `classification` | 4.3의 A~D |
| `occ_impl` / `spa_impl` | 구현 위치(Validator 클래스, Angular 컴포넌트) |

> 1~2번을 자동으로 뽑는 도구(가칭 `form-validation-analyzer`)를 `javaTool`에 만들 계획이다. extension-resource-analyzer의 `resource-files.csv`로 extension별로 나누고, extension-analyzer의 `dependencies.csv`로 의존 관계를 판정한다.

### 4.2 화면마다 OCC 엔드포인트를 정한다

각 화면이 이행 후 어떤 OCC 엔드포인트를 호출하는지 정한다.

- **표준 OCC 엔드포인트가 있다**: 표준 엔드포인트의 체크를 확인하고 현행 인벤토리와 **비교**한다. 표준에 없는 규칙만 4.4로 추가한다.
- **표준이 없다**: 커스텀 OCC 엔드포인트를 만든다. 체크는 모두 4.4로 새로 구현한다. 커스텀 엔드포인트를 어떻게 만들지는 [컨트롤러 조사 문서][R06]와 함께 정한다.
- B2B 등 addon 기능은 대응하는 OCC extension(`b2bocc` 등)의 엔드포인트를 먼저 확인한다.

### 4.3 규칙 분류

인벤토리의 규칙마다 아래 중 하나로 분류한다.

| 분류 | 의미 | 할 일 |
|---|---|---|
| A | 표준 OCC가 이미 같은 체크를 한다 | 서버 구현 없음. 메시지만 맞춘다. |
| B | OCC에 체크를 추가해야 한다 | 4.4 / 5장 |
| C | 화면에서만 체크하면 된다 | 4.5 / 6장 |
| D | 이행 후에는 필요 없다(JSP·화면 흐름 전용) | 폐기. 폐기 이유를 남긴다. |

A, B, C는 화면 체크(6장)도 함께 구현한다. 분류가 끝나면 **누락 확인**을 한다. 인벤토리의 모든 행이 A~D 중 하나이고, B와 C에는 구현 위치가 적혀 있어야 한다.

### 4.4 OCC 구현 → 5장

### 4.5 Spartacus 구현 → 6장

### 4.6 메시지 이행

- 화면에 바로 표시하는 문구(필수 입력, 길이 초과 등)는 Spartacus의 i18n 리소스로 옮긴다.
- 서버만 판단할 수 있는 에러(이메일 중복 등)는 OCC 에러 응답의 내용을 Spartacus에서 어떤 문구로 보여 줄지 정한다. OCC 에러 메시지를 그대로 화면에 보여 줄지, 에러의 종류와 필드를 보고 Spartacus i18n 문구로 바꿀지 정해서 통일한다.
- 현행 메시지 키 이름은 인벤토리에 남겨 두면 대응 관계를 추적하기 쉽다.

### 4.7 테스트

- **OCC 단독 테스트**: 화면을 거치지 않고 API를 직접 호출한다(필수 누락, 길이 초과, 형식 오류, 경계값). 화면 체크를 우회한 요청이 서버에서 막히는지가 핵심이다.
- **화면 테스트**: Spartacus 화면에서 같은 규칙이 즉시 표시되는지, 서버 에러가 올바른 필드나 메시지로 표시되는지 확인한다.
- **비교 테스트**: 같은 입력을 현행 Accelerator 화면과 이행 후 화면에 넣어 결과(통과/에러, 에러 대상 필드)가 같은지 확인한다. 인벤토리 행마다 테스트 케이스를 하나 이상 둔다.

## 5. OCC(서버) 구현

### 5.1 기본 방식: Spring Validator + XML 빈 + `validate(...)`

OCC 컨트롤러의 공통 부모 `de.hybris.platform.commercewebservices.core.v2.controller.BaseController`에는 `protected void validate(Object object, String objectName, Validator validator)`가 있다. [확인][R01]

```java
// OCC 커스텀 컨트롤러 (예시)
@Resource(name = "paidMembershipWsDTOValidator")
private Validator paidMembershipWsDTOValidator;

@PostMapping(...)
public PaidMembershipWsDTO register(@RequestBody final PaidMembershipWsDTO body) {
    validate(body, "paidMembership", paidMembershipWsDTOValidator);
    ...
}
```

```java
// WsDTO를 체크하는 Validator (예시)
public class PaidMembershipWsDTOValidator implements Validator {
    @Override
    public boolean supports(final Class<?> clazz) {
        return PaidMembershipWsDTO.class.isAssignableFrom(clazz);
    }

    @Override
    public void validate(final Object target, final Errors errors) {
        ValidationUtils.rejectIfEmptyOrWhitespace(errors, "accountNumber", "field.required");
        ...
    }
}
```

```xml
<!-- OCC extension의 web spring XML (예시) -->
<bean id="paidMembershipWsDTOValidator" class="...PaidMembershipWsDTOValidator"/>
```

- **대상이 Form에서 WsDTO로 바뀐다.** `rejectValue`의 필드 이름은 WsDTO의 속성 이름이어야 한다. Form 필드 이름과 다르면 인벤토리의 `wsdto_property`로 맞춘다.
- **현행 storefront Validator는 그대로 재사용할 수 없다.** `supports()`와 캐스트가 Form 클래스를 대상으로 하기 때문이다. 판단 로직이 길거나 Accelerator와 병행 운영하는 기간이 있다면, 로직을 facades나 core 같은 공통 extension의 클래스로 빼서 storefront Validator와 OCC Validator가 함께 호출하게 하는 방법이 있다. 이렇게 하면 두 화면에서 규칙이 어긋나지 않는다.
- **Validator를 둘 extension**: OCC 커스텀 extension에 둔다. 공통 로직을 다른 extension에 둔다면 OCC extension이 그 extension을 `requires-extension`으로 의존해야 한다.
- **여러 Validator를 묶을 때**: 공통 규칙과 화면별 규칙을 따로 만들어 차례로 호출하거나 하나로 묶는다. 표준 OCC에 여러 Validator를 묶는 클래스가 있는지는 실제 소스로 확인한다. [추정]

### 5.2 표준 OCC 엔드포인트의 체크를 바꾸거나 추가할 때

- 표준 엔드포인트가 쓰는 Validator 빈을 찾고, 같은 빈 이름(또는 alias)으로 재정의하거나 그 빈이 쓰는 목록에 규칙을 추가한다. [추정] 빈 이름은 버전마다 다를 수 있으므로 실제 Spring XML에서 확인한다.
- 재정의한 빈이 실제로 이기는지(최종 승자인지)는 [spring-bean-analyzer-from-xml][R07]로 확인한다. OCC는 storefront와 다른 web 컨텍스트이므로 **OCC web 컨텍스트 기준**으로 본다.
- 표준 컨트롤러 자체를 고쳐야 하는 경우는 [컨트롤러 조사 문서][R06]의 방침을 따른다.

### 5.3 Bean Validation(`@Valid`)을 쓸 경우

쓸 수는 있지만 아래를 먼저 정해야 한다.

- WsDTO는 `*-beans.xml`에서 생성되는 클래스이므로 Java 파일에 어노테이션을 직접 쓸 수 없다. beans.xml에서 속성에 어노테이션을 붙이는 방법을 써야 한다. [추정: 2211-jdk21의 beans.xml 스키마에서 확인 필요]
- 검증 실패 시 Spring MVC가 던지는 예외가 OCC의 에러 응답(`ErrorListWsDTO`) 형식으로 바뀌는지 확인해야 한다. 바뀌지 않으면 예외 핸들러를 추가해야 한다. [추정]
- 같은 프로젝트 안에서 Validator 방식과 `@Valid` 방식이 섞이면 에러 형식과 메시지 관리가 둘로 나뉜다. **둘 중 하나로 통일한다.** 특별한 이유가 없으면 5.1의 Validator 방식을 권장한다. 표준 OCC 코드와 같은 방식이기 때문이다.

### 5.4 에러 응답

- `BaseController`의 예외 핸들러는 `ErrorListWsDTO`(`de.hybris.platform.webservicescommons.dto.error.ErrorListWsDTO`)를 반환한다(HTTP 400). [확인][R01] 이메일 중복(`DuplicateUidException`)도 여기서 처리된다. [확인][R01]
- `validate(...)`가 실패하면 에러 목록의 각 항목에 에러 종류와 대상 필드(`subject` 등)가 들어간다. [추정] 실제 응답의 JSON을 한 번 확인하고, Spartacus에서 필드와 연결할 키를 정한다.

## 6. Spartacus(화면) 구현

- **표준 화면 컴포넌트를 먼저 확인한다.** 회원가입, 주소 입력, 비밀번호 변경 등 표준 컴포넌트에는 이미 폼 체크가 들어 있다. 현행과 다른 규칙만 컴포넌트를 확장하거나 교체해서 바꾼다. [추정]
- 커스텀 화면은 Angular Reactive Forms의 `Validators`(`required`, `minLength`, `maxLength`, `pattern`, `email`)로 구현한다. 이메일 형식이나 비밀번호 규칙처럼 Spartacus가 제공하는 검증 함수가 있으면 그것을 쓴다. [추정: 사용하는 Spartacus 버전의 `@spartacus/storefront` 소스에서 함수 이름과 규칙을 확인 필요]
- 참고로 Spartacus 문서의 "Basic Form Validations"는 Financial Services 용 dynamicforms 라이브러리에 관한 것이다(4.x 문서). 일반 storefront 폼의 설명이 아니다. [확인][R04]
- **서버 에러 표시**: OCC가 400과 에러 목록을 반환하면 그 필드나 메시지를 화면에 보여 준다. 필드와 연결할 수 있는 에러는 해당 입력란에, 아니면 화면 상단의 글로벌 메시지로 보여 주도록 정한다.
- **문구**: 4.6에서 정한 i18n 키를 쓴다.

## 7. 어노테이션별 대응표

| 현행 어노테이션 | OCC Validator(예) | Angular(예) | 주의 |
|---|---|---|---|
| `@NotNull` | `rejectValue`(null) | `Validators.required` | Form에서는 빈 문자열이 `null`이 아닐 수 있다. 현행 동작을 확인한다. |
| `@NotEmpty` / `@NotBlank` | `ValidationUtils.rejectIfEmpty` / `rejectIfEmptyOrWhitespace` | `Validators.required`(공백만 입력은 별도 처리) | 공백만 입력한 경우의 판정을 현행과 맞춘다. |
| `@Size(min, max)` | 길이 체크 | `Validators.minLength` / `maxLength` | 문자 수 계산(서로게이트 쌍, 전각 문자)을 서버와 화면에서 맞춘다. |
| `@Pattern(regexp)` | 정규식 체크 | `Validators.pattern` | Java와 JavaScript 정규식은 문법이 다를 수 있다(플래그, `\p{…}` 등). 양쪽에서 같은 결과인지 테스트한다. |
| `@Email` | 이메일 형식 체크 | 이메일 검증 함수 | 허용 범위가 구현마다 다르다. 서버 판정을 기준으로 한다. |
| `@Min` / `@Max` / `@Digits` | 숫자 범위 체크 | `Validators.min` / `max` | 문자열로 오는 숫자의 변환 실패도 처리한다. |
| `@Past` / `@Future` | 날짜 체크 | 커스텀 검증기 | 서버와 브라우저의 시간대 차이에 주의한다. |
| `@AssertTrue`(동의 체크 등) | 값 체크 | `Validators.requiredTrue` | 기록이 필요하면 서버에서도 체크한다(3장). |
| 커스텀 `@Constraint` | 같은 로직의 Validator | 커스텀 검증기 | 구현 클래스(`validatedBy`)의 로직을 인벤토리에 함께 적는다. |
| 클래스 단위 체크(여러 필드 비교) | Validator의 `reject` / `rejectValue` | `FormGroup` 단위 검증기 | 에러를 어느 필드에 표시할지 정한다. |

## 8. 사례별 주의점

- **필드 이름이 바뀐다.** Form 필드, WsDTO 속성, Angular 폼 컨트롤 이름이 서로 다를 수 있다. 인벤토리에서 세 이름을 대응시켜 두지 않으면 서버 에러를 화면 필드에 연결할 수 없다.
- **`groups`나 조건부 체크.** 같은 Form을 여러 화면에서 쓰면서 상황에 따라 체크가 달라지는 경우가 있다. 이행 후에는 엔드포인트마다 Validator를 나누는 편이 알기 쉽다.
- **상속 Form과 Validator.** 부모 쪽 규칙이 빠지기 쉽다. 4.1의 상속 확인을 반드시 한다.
- **addon.** 원본(`acceleratoraddon/web/src`)과 storefront 복사본(`web/addonsrc`)이 다르게 수정돼 있지 않은지 확인한다. 둘이 다르면 실제로 빌드에 쓰이는 것이 무엇인지 먼저 정한다.
- **병행 운영.** Accelerator 화면과 Composable Storefront가 함께 운영되는 기간이 있다면, 5.1처럼 공통 로직으로 빼서 규칙이 어긋나지 않게 한다.
- **보안.** 길이 제한, 허용 문자, HTML 이스케이프는 화면 체크와 관계없이 서버에서 처리한다. Spartacus는 브라우저에서 동작하므로 화면 체크는 언제든 우회될 수 있다.

## 9. 체크리스트

- [ ] 인벤토리(4.1)에 어노테이션, Validator, 컨트롤러 체크, 메시지가 모두 들어갔다.
- [ ] 부모 Form과 부모 Validator의 규칙도 들어갔다.
- [ ] addon 복사본을 중복으로 세지 않았다.
- [ ] 모든 화면에 이행 후 OCC 엔드포인트가 정해졌다(4.2).
- [ ] 모든 규칙이 A~D로 분류됐다(4.3).
- [ ] B 규칙마다 OCC Validator와 그 빈이 있고, 빈이 OCC web 컨텍스트의 최종 승자다.
- [ ] OCC 체크 방식(Validator 또는 `@Valid`)을 하나로 정했다.
- [ ] 필드 이름 대응(Form ↔ WsDTO ↔ Angular)이 정리됐다.
- [ ] 에러 응답 형식을 실제로 확인했고, 화면 표시 방법을 정했다.
- [ ] 메시지가 언어별로 옮겨졌다.
- [ ] OCC 단독 테스트, 화면 테스트, 비교 테스트를 했다.

## 10. 미확인 사항과 확인 방법

| 항목 | 확인 방법 |
|---|---|
| 표준 OCC 코드에서 `@Valid`와 Validator 방식이 각각 얼마나 쓰이는가 | 아래 명령 1, 2 |
| `validate(...)` 실패 시 던지는 예외와 에러 응답 JSON | 표준 엔드포인트에 잘못된 값을 보내 응답을 확인 |
| 표준 OCC Validator 빈 이름과 여러 Validator를 묶는 클래스 | OCC extension의 web spring XML 검색, spring-bean-analyzer-from-xml 결과 |
| beans.xml에서 WsDTO 속성에 어노테이션을 붙이는 방법(쓸 경우) | `bin/platform`의 beans.xml 스키마(XSD) 확인 |
| Spartacus가 제공하는 검증 함수와 표준 컴포넌트의 체크 규칙 | 사용하는 Spartacus 버전의 소스 확인 |

`C:\hybris`는 실제 경로로 바꾼다.

1. `@Valid`나 Bean Validation을 쓰는 곳:

```powershell
Get-ChildItem C:\hybris\hybris\bin\modules -Recurse -Include *.java -Path *webservices* | Select-String -Pattern '@Valid\b|javax\.validation|jakarta\.validation' | Group-Object Path | Select-Object Count, Name
```

2. Spring Validator를 직접 호출하거나 구현하는 곳:

```powershell
Get-ChildItem C:\hybris\hybris\bin\modules -Recurse -Include *.java -Path *webservices* | Select-String -Pattern 'validate\(.*,\s*"[^"]+",\s*\w+[Vv]alidator\)|implements\s+Validator' | Group-Object Path | Select-Object Count, Name
```

## 참고자료

| 번호 | 자료 | 비고 |
|---|---|---|
| [R01][r01] | `BaseController` Javadoc (commercewebservices, 2211.8) | `validate(Object, String, Validator)`, `ErrorListWsDTO`를 반환하는 예외 핸들러 |
| [R02][r02] | `SampleWsDTOValidator` Javadoc (ywebservices 템플릿, 2005) | Spring `Validator` 구현 샘플. 버전이 오래된 문서다. |
| [R03][r03] | SAP Learning: Understanding Data Validation in SAP Commerce Cloud UIs | 플랫폼 Data Validation Framework(Backoffice와 모델 저장). OCC 요청 검증과는 다른 구조다. |
| [R04][r04] | Spartacus Docs: Basic Form Validations | dynamicforms 라이브러리(Financial Services)에 관한 문서. 4.x |
| [R05][r05] | java-ancestor-analyzer README (이 저장소) | Form 상속 추적 |
| [R06][r06] | 컨트롤러 아키텍처·구성·유형 조사 (이 저장소) | OCC 컨트롤러 구성 |
| [R07][r07] | spring-bean-analyzer-from-xml README (이 저장소) | 빈 최종 승자 확인 |

[r01]: https://help.sap.com/doc/5981aa9b2c424a6cabec5906d38c7875/2211.8/en-US/de/hybris/platform/commercewebservices/core/v2/controller/BaseController.html
[r02]: https://help.sap.com/doc/61058561bffb416395816991f147f6f0/2005/en-US/ywebservicespackage/validator/SampleWsDTOValidator.html
[r03]: https://learning.sap.com/courses/configuring-essential-tasks-in-sap-commerce-cloud-via-the-backoffice-administration-cockpit/understanding-data-validation-in-sap-commerce-cloud-uis
[r04]: https://sap.github.io/spartacus-docs/basic-form-validations
[r05]: ../../javaTool/java-ancestor-analyzer/README.md
[r06]: ../controller/sap-commerce-2211-jdk21-controller-architecture-and-types.md
[r07]: ../../javaTool/spring-bean-analyzer-from-xml/README.md
