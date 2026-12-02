# SAP Commerce 2211-jdk21 컨트롤러 어노테이션 분석 계획

- 작성일: 2026-12-02
- 목적: 컨트롤러 클래스 후보 전수조사의 2·3번인 직접 선언 어노테이션과 커스텀 합성 어노테이션의 조사 방법 구체화
- 대상: SAP Commerce 2211-jdk21 분석 범위에 포함되는 Java 소스와 JAR 내부 클래스
- 문서 성격: 분석 구현 및 검증을 위한 계획. 실제 클래스 추출이나 런타임 검증을 완료한 결과가 아님

## 1. 조사 원칙과 범위

**클래스에 선언된 어노테이션의 실제 타입을 확인하고, 그 타입에서 Spring의 `@Controller`까지 이어지는 메타 어노테이션 경로를 찾는다.**

이 문서에서 다루는 전수조사 항목은 다음 두 가지다.

- **2번:** 해당 클래스의 선언부에 실제 Spring `@Controller` 또는 `@RestController`가 직접 선언되어 있는지 조사한다.
- **3번:** 해당 클래스의 선언부에 선언된 커스텀 어노테이션에서 메타 어노테이션 관계를 따라 Spring `@Controller`에 도달할 수 있는지 조사한다.

부모 클래스·인터페이스의 어노테이션과 상속·구현 관계는 **8번 조사**에서 별도로 연결한다. XML·위젯·Java 설정을 통한 등록, 빈 등록 여부, 실제 요청 처리 여부도 별도 검증 대상이다.

이 계획의 결과는 **어노테이션을 근거로 한 컨트롤러 클래스 후보 목록**이다. 2·3번에서 근거를 발견하지 못했다는 사실만으로 컨트롤러가 아니라고 판정하지 않는다.

## 2. 단계별 진행 계획

### 2.1 분석 대상과 의존성 확정

SAP Commerce `2211-jdk21`의 정확한 패치 버전과 분석할 소스·JAR 목록을 확보한다. 함께 제공된 Spring JAR의 버전도 확인한다.

어노테이션 정의가 프로젝트 소스에 없고 의존 JAR에만 있을 수 있으므로 클래스패스에 포함되는 라이브러리까지 조사한다. 확장이나 웹 애플리케이션별로 클래스패스가 다르면 그 구분도 보존한다.

같은 완전한 타입 이름이 여러 위치에 있으면 출처와 해당 분석 클래스패스를 함께 기록한다. 서로 다른 웹 애플리케이션의 타입을 하나의 전역 정의로 임의 병합하지 않는다. 실제로 사용할 정의를 확정할 수 없는 경우에는 모호성으로 남긴다.

**산출 정보:** 대상 버전, 소스·JAR 목록, Spring 버전, 분석 클래스패스와 출처.

### 2.2 타입과 선언 위치를 기준으로 정보 수집

Java 소스는 구문 트리인 AST로 분석하여 다음 정보를 추출한다.

- 클래스·인터페이스·어노테이션 등 선언의 종류
- 패키지를 포함한 타입 이름
- 해당 타입의 선언부에 직접 붙은 어노테이션
- 소스 파일과 선언 위치

같은 파일에 클래스가 두 개 있으면 각각 따로 기록한다. 메서드·필드에 붙은 어노테이션이나 중첩 클래스의 어노테이션을 바깥 클래스의 것으로 처리하지 않는다. 주석·문자열·import 문에 이름이 등장한 것만으로 선언으로 판정하지 않는다.

JAR 내부의 `.class`는 바이트코드 메타데이터를 읽는다. Spring의 `MetadataReader`는 ASM으로 읽은 클래스 메타데이터에 접근하는 API를 제공한다. [R01][r01]

**산출 정보:** 타입별 선언 종류·위치·직접 선언 어노테이션 목록.

### 2.3 어노테이션 이름을 실제 타입으로 해석

소스의 `@Controller`라는 글자만으로 판정하지 않는다. 패키지, import, 중첩 타입, 의존성을 해석하여 다음과 같은 완전한 이름으로 확정한다.

```text
org.springframework.stereotype.Controller
org.springframework.web.bind.annotation.RestController
com.example.custom.Controller
```

세 번째는 이름이 같더라도 별개의 어노테이션이다. 그 정의를 확인하기 전에는 Spring 컨트롤러의 근거로 삼지 않는다. 완전한 타입 이름으로 직접 표기한 어노테이션과 와일드카드 import를 통해 참조한 어노테이션도 동일하게 타입을 확인한다.

소스에서는 타입 해석 기능을 가진 Java 분석기를 사용하고, 클래스 파일에서는 기록된 어노테이션 타입 정보를 읽는다. Spring의 `AnnotationMetadata`도 직접 선언된 어노테이션의 완전한 타입 이름을 조회하는 기능을 제공한다. [R02][r02]

타입을 확정하지 못하면 추측하지 않고 **미해결**로 기록한다.

**산출 정보:** 어노테이션 사용 위치와 실제 타입의 대응, 정의의 출처, 해석 상태.

### 2.4 메타 어노테이션 관계 그래프 작성과 탐색

어노테이션 타입마다 그 선언부에 붙은 어노테이션을 조사한다. 관계의 방향은 다음과 같이 정의한다.

```text
A → B: 어노테이션 A의 정의에 @B가 선언되어 있음
```

예를 들어 다음 관계를 발견했다고 가정한다. 아래 커스텀 타입 이름은 설명을 위해 축약한 예시다.

```text
@BusinessEndpoint 정의에 @ApiEndpoint가 선언됨
@ApiEndpoint 정의에 @RestController가 선언됨
@RestController 정의에 @Controller가 선언됨
```

이를 다음 경로로 저장한다.

```text
BusinessEndpoint → ApiEndpoint → RestController → Controller
```

이 조사를 의존 JAR의 어노테이션 정의까지 반복한다. 커스텀 어노테이션의 이름이 `Controller`로 끝나지 않더라도 발견할 수 있어야 한다.

구현할 때는 관계 그래프를 만든 뒤 **`org.springframework.stereotype.Controller`에서 간선을 거꾸로 탐색**한다. 그러면 `Controller`로 이어지는 모든 어노테이션을 구할 수 있다. 방문한 타입을 기록하여 순환 관계가 있어도 탐색이 종료되도록 한다.

재귀 DFS를 사용하는 경우에도 순환으로 인해 일시적으로 탐색을 중단한 결과를 최종적인 음성 판정으로 캐시하지 않는다. 조사하지 못한 정의나 간선은 미해결 상태로 남긴다.

**산출 정보:** 메타 어노테이션 관계와 각 후보 어노테이션에서 `Controller`까지의 근거 경로.

### 2.5 각 클래스의 선언과 그래프 대조

각 클래스에 직접 선언된 어노테이션을 기준으로 결과를 분류한다.

- **직접 선언:** 실제 Spring `@Controller` 또는 `@RestController`가 선언되어 있다.
- **합성 어노테이션을 통한 선언:** 선언된 어노테이션에서 메타 어노테이션 관계를 따라 `@Controller`에 도달한다.
- **2·3번 근거 미발견:** 필요한 정의와 관련 경로를 모두 확인했지만 해당 경로가 없다.
- **미해결:** 정의 누락이나 타입 모호성 등으로 경로 유무를 확정하지 못했다.

직접 `@RestController`를 선언한 클래스는 2번으로 분류하되, 그 메타 어노테이션 경로도 근거로 보존할 수 있다.

하나의 클래스에 여러 어노테이션이 있고 그중 하나에서 확실한 근거 경로를 발견했다면 해당 후보를 기록한다. 다른 어노테이션의 해석 실패는 별도 이슈로 함께 남긴다.

어노테이션 선언인 `@interface` 자체는 관계 분석에 사용하되 컨트롤러 **클래스** 목록에는 넣지 않는다. 추상 클래스는 별도 표시하여 후보에 남긴다.

**산출 정보:** 직접 선언 후보, 합성 어노테이션 후보, 근거 미발견 항목, 미해결 항목.

### 2.6 대상 Spring 버전의 처리 결과와 대조

그래프에서 경로를 찾은 결과를 대상 환경과 같은 버전의 Spring API로 검증한다. 소스에서만 확인되는 선언은 `@Retention`과 컴파일된 클래스의 메타데이터도 대조한다.

검증에는 `MergedAnnotations`를 활용할 수 있다. 이 API는 직접 선언과 메타 어노테이션을 함께 조회한다. [R03][r03]

2·3번 검증에서는 **`SearchStrategy.DIRECT`**를 사용하여 부모 클래스나 인터페이스의 조사 결과가 섞이지 않도록 한다. `DIRECT`는 상속 탐색을 하지 않는 전략이며, 메타 어노테이션 조회와는 구별된다. [R04][r04]

상속·구현 관계는 이후 8번 조사에서 연결한다. 빈 등록 여부, component scan 범위, 실제 요청 처리 가능 여부 역시 별도 검증 대상으로 둔다.

아래 공식 자료는 Spring 6.2 API 설명의 근거다. SAP Commerce의 실제 패치에 포함된 Spring 버전이 이와 같다고 전제하지 않으며, 구현·검증에는 앞 단계에서 확인한 버전을 사용한다.

**산출 정보:** 구조적 경로와 Spring 메타데이터 처리 결과의 일치·불일치·검증 불가 여부.

### 2.7 판정 근거와 미해결 사항 기록

각 후보에는 최소한 다음 정보를 기록한다.

```text
대상 클래스: com.example.order.OrderEndpoint
원본 위치: 소스 파일 또는 JAR 내부 경로
분석 클래스패스: 해당 확장 또는 웹 애플리케이션의 분석 범위
직접 선언된 어노테이션: com.example.BusinessEndpoint
판정: 합성 어노테이션을 통한 선언

근거 경로:
com.example.BusinessEndpoint
→ com.example.ApiEndpoint
→ org.springframework.web.bind.annotation.RestController
→ org.springframework.stereotype.Controller

Spring 메타데이터 대조 결과: 일치 / 불일치 / 검증 불가
미해결 사항: 누락된 정의, 중복 타입, 파싱 실패 등
```

이 예시는 기록 형식을 설명하기 위한 것이며 실제 SAP Commerce 클래스 조사 결과가 아니다.

미해결 목록에는 발생 위치, 원인, 영향을 받는 타입, 추가로 필요한 소스·JAR 또는 클래스패스 정보를 기록한다.

## 3. 필수 검증 사례

1. 실제 Spring `@Controller`의 직접 선언을 발견한다.
2. 실제 Spring `@RestController`의 직접 선언을 발견한다.
3. 여러 단계의 커스텀 합성 어노테이션 경로를 발견한다.
4. 이름만 같은 무관한 `@Controller`를 Spring 어노테이션으로 오인하지 않는다.
5. JAR에만 정의된 커스텀 어노테이션도 추적한다.
6. 메타 어노테이션 관계가 순환해도 종료하며, 순환 때문에 유효한 경로를 누락하지 않는다.
7. 정의 누락·파싱 실패·타입 모호성을 근거 미발견과 구별한다.
8. 부모 클래스에만 어노테이션이 있는 경우 2·3번의 직접 근거로 섞지 않고 8번 조사로 넘긴다.
9. 같은 파일의 여러 타입과 중첩 타입의 어노테이션을 구별한다.
10. 동일한 완전한 타입 이름이 여러 출처에 있을 때 분석 클래스패스에 따라 정의를 구분하거나 미해결로 남긴다.

## 4. 완료 기준

- 모든 양성 판정에 대상 클래스, 실제 어노테이션 타입, 출처, 근거 경로가 있다.
- 해석하지 못한 항목을 누락하지 않고 미해결 목록으로 집계한다.
- 필요한 정의를 모두 확인한 경우에만 2·3번 근거 미발견으로 판정한다.
- 대상 Spring 버전과의 대조 결과를 기록하고, 검증하지 못한 항목도 구분한다.
- 2·3번의 어노테이션 근거와 8번의 상속 근거를 구분하여 이후 통합할 수 있다.
- 정적 후보 발견과 실제 런타임 컨트롤러 활성 여부를 구별한다.

## 5. 공식 근거 자료

- **R01. MetadataReader — Spring Framework 6.2 API:** ASM으로 읽은 클래스 메타데이터 및 어노테이션 메타데이터 접근.
  <https://docs.spring.io/spring-framework/docs/6.2.x/javadoc-api/org/springframework/core/type/classreading/MetadataReader.html>
- **R02. AnnotationMetadata — Spring Framework 6.2 API:** 클래스에 직접 선언된 어노테이션의 완전한 타입 이름, 메타 어노테이션 정보, 클래스 로딩 없이 접근하는 메타데이터 인터페이스. 클래스패스에 필요한 타입이 없으면 일부 어노테이션 정보를 조회할 수 없다는 제한도 명시한다.
  <https://docs.spring.io/spring-framework/docs/6.2.x/javadoc-api/org/springframework/core/type/AnnotationMetadata.html>
- **R03. MergedAnnotations — Spring Framework 6.2.8 API:** 직접 선언과 메타 어노테이션 조회, 어노테이션 관계 및 검색 전략.
  <https://docs.spring.io/spring-framework/docs/6.2.8/javadoc-api/org/springframework/core/annotation/MergedAnnotations.html>
- **R04. MergedAnnotations.SearchStrategy — Spring Framework 6.2 API:** `DIRECT`와 `TYPE_HIERARCHY` 등 탐색 범위의 차이.
  <https://docs.spring.io/spring-framework/docs/6.2.x/javadoc-api/org/springframework/core/annotation/MergedAnnotations.SearchStrategy.html>

[r01]: https://docs.spring.io/spring-framework/docs/6.2.x/javadoc-api/org/springframework/core/type/classreading/MetadataReader.html
[r02]: https://docs.spring.io/spring-framework/docs/6.2.x/javadoc-api/org/springframework/core/type/AnnotationMetadata.html
[r03]: https://docs.spring.io/spring-framework/docs/6.2.8/javadoc-api/org/springframework/core/annotation/MergedAnnotations.html
[r04]: https://docs.spring.io/spring-framework/docs/6.2.x/javadoc-api/org/springframework/core/annotation/MergedAnnotations.SearchStrategy.html
