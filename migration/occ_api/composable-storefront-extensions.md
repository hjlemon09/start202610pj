# 1-2-1. Composable Storefront 사용을 위한 localextensions.xml 구성 조사

## 문서 정보

- 조사일: 2026-12-01
- 대응 항목: `migration_content.txt`의 `1-2-1.`
- 대상: SAP Commerce **2211-jdk21**에서 기존 Accelerator 프로젝트를 유지하며 Composable Storefront용 백엔드 API를 구성하는 로컬 개발 환경
- 입력 자료:
  - [이행 조사 목차](../migration_content.txt)(`migration_content.txt`): 대상 버전, 대응 항목 `1-2-1.`, 조사 전제(`1-1-1.`, `1-1-2.`)
  - [현행 활성 엑스텐션 목록](../accelerator_extension_activated_list.txt)(`accelerator_extension_activated_list.txt`): 현행에 활성으로 기록된 엑스텐션과 그 항목 번호
- 범위: 명시 등록할 엑스텐션, 이미 활성으로 기록된 엑스텐션, 자동 로딩 의존성, 기능별 선택 구성
- 범위 밖: 실제 SAP 설치본 수정·빌드·기동, 데이터 이행 상세, 프런트엔드 구현, CCv2의 `manifest.json` 상세 작성
- deprecated 표시: deprecated된 AddOn 방식 OCC를 다루는 공식 문서([S18 (deprecated)][s18])는 참조할 때마다 번호 옆에 `(deprecated)`를 붙인다.

## 1. 결론

현재 제공된 활성 목록을 기준으로, **가장 먼저 추가 여부를 확인할 엑스텐션은 `cmsocc`**이다. 기본 OCC 서버인 `commercewebservices`, B2B OCC인 `b2bocc`, JDK 21용 OAuth 엑스텐션 3개는 이미 목록에 기재되어 있다.

표준 Composable Storefront의 기본 커머스 API와 CMS 기반 화면을 구성할 때에는 **`commercewebservices`와 `cmsocc`를 기능 진입점으로 관리**하고, B2B API를 사용하는 경우 **`b2bocc`를 함께 유지·확인**하는 구성이 적절하다. 이 명시 등록 방식은 공식 문서의 역할·설치 안내·로딩 규칙을 종합한 **본 프로젝트용 구성 제안**이다. SAP가 모든 사이트에 동일한 최소 3종을 반드시 직접 등록하라고 규정한 목록은 아니다. [S01][s01] [S02][s02] [S03][s03] [S04][s04] [S05][s05]

Composable Storefront 자체는 Angular 기반 프런트엔드이다. `localextensions.xml`에는 그 프런트엔드가 호출할 Commerce 백엔드 구성을 등록하며, Angular 라이브러리 설치와는 별도 작업이다. [S01][s01]

| 구분 | 현행에 대한 결론 |
|---|---|
| 기본 OCC | `commercewebservices`는 이미 활성 목록에 있다. 실제 로딩을 확인하고 유지한다. 중복 추가하지 않는다. |
| Storefront 소비용 CMS OCC | `cmsocc`는 목록에 없다. 실제로 미로딩이고 이를 대체하는 커스텀 API도 없다면 명시 추가한다. |
| B2B OCC | `b2bocc`와 `b2bwebservicescommons`는 이미 목록에 있다. B2B API 사용에 맞춰 유지·검증한다. |
| OAuth | `authorizationserver`, `resourceserver`, `oauth2commons`는 이미 목록에 있다. 기본 구성·자동 로딩 여부를 확인하며, 신규 추가 대상으로 반복 기재하지 않는다. |
| 조건부 API | `acceleratorocc`, `assistedservicewebservices`, `customerticketingocc` 등은 실제 사용하는 기능에 맞춰 추가한다. |
| 샘플 데이터 | 기존 사이트를 이행한다는 이유만으로 `spartacussampledata`를 일률 필수로 추가하지 않는다. |

**`cmsocc` 한 개를 추가하면 전체 이행이 끝난다는 뜻은 아니다.** 이 결론은 엑스텐션 구성 차이에 대한 판단이며, CMS 데이터·인증·CORS·기능별 API와 커스텀 로직 검증이 별도로 필요하다.

## 2. 조사 전제와 현행 자료의 한계

- 2-1. `migration_content.txt`의 `1-1-1.`은 설치 버전을 `2211-jdk21`로 지정한다. 따라서 JDK 17 기반 2211 또는 2205의 OAuth 설정을 그대로 적용하지 않는다.
- 2-2. `1-1-2.`에는 Composable Storefront용 표준 엑스텐션이 비활성이라는 전제가 있지만, 별도의 활성 목록에는 `commercewebservices`, `b2bocc`, OAuth 3개가 이미 기재되어 있다. **이 문서는 활성 목록에 기재된 상태를 기준으로 차이를 조사**하며, 실제 환경의 어느 상태가 맞는지는 확인해야 한다.
- 2-3. 활성 목록은 사람이 정리한 텍스트이다. 실제 `localextensions.xml`, 배포본의 각 `extensioninfo.xml`, 빌드의 최종 로딩 목록, 서버의 API 응답은 이번 조사에서 확인하지 않았다.
- 2-4. 따라서 **목록 미기재와 실제 비활성은 동일하지 않다.** 커스텀 엑스텐션의 의존성 또는 경로 자동 로딩으로 이미 포함됐을 가능성이 있다.
- 2-5. Composable Storefront의 구체적인 프런트엔드 버전과 Commerce의 `2211-jdk21.x` 업데이트 번호는 미확정이다. 기능별 API와 인증 호환성은 해당 조합으로 확정한다. SAP도 프런트엔드·백엔드의 호환성과 기능별 API 제공 버전을 구분한다. [S17][s17]

## 3. 기능상 필수와 XML 명시 등록의 차이

### 3-1. 기본 로딩 규칙

SAP 공식 문서에 따르면, 이름으로 엑스텐션을 등록하려면 해당 엑스텐션을 찾을 수 있는 검색 경로를 먼저 설정한다. 명시된 엑스텐션의 `extensioninfo.xml`에 선언된 의존성은 검색 경로 안에서 자동으로 로드될 수 있다. 특정 경로의 `autoload="true"`는 그 경로의 엑스텐션을 일괄 로드하는 설정이다. [S04][s04]

따라서 아래 두 문장은 다르다.

- **기능상 필요:** 해당 API를 구현하는 엑스텐션이 최종 로딩 결과에 있어야 한다.
- **반드시 직접 표기:** 다른 의존성이나 자동 로딩으로 포함되는 경우에도 XML에 같은 이름을 별도 선언해야 한다.

본 문서에서는 운영할 API의 구성을 분명히 하기 위해 주요 기능 진입점을 명시하는 방식을 제안한다. **이미 로드되는 모든 하위 의존성까지 하나씩 다시 나열할 필요는 없다.** [S04][s04] [S05][s05]

### 3-2. Platform 기본 엑스텐션과 OAuth

SAP는 Platform 엑스텐션에 대한 기본 로딩·의존성 처리 규칙을 제공한다. 기본 동작을 비활성화한 구성에서는 필요한 엑스텐션을 직접 포함해야 하므로, 실제 `localextensions.xml`의 자동 로딩 설정을 함께 확인한다. **Platform 기본 로딩 설정과 개별 `<path>`의 디렉터리 자동 로딩을 혼동하지 않는다.** [S04][s04] [S05][s05]

JDK 21의 새 OAuth 구현은 `oauth2`를 `authorizationserver`, `resourceserver`, `oauth2commons`로 대체하며, SAP는 새 엑스텐션들이 기본 구성에 포함된다고 설명한다. 현행 목록에서도 이 3개는 `bin/platform/ext/` 아래에 기재되어 있다. 따라서 **3개를 모두 신규로 직접 추가해야 한다고 결론 내릴 근거는 없다.** 기본 로딩을 비활성화했거나 실제 최종 로딩에서 빠진 경우에 한해 명시 등록 등의 보완을 한다. [S06][s06] [S07][s07]

## 4. 엑스텐션별 명시 등록 판단

### 4-1. 기본 API·CMS·B2B·인증

아래의 현행 위치 번호는 제공된 `accelerator_extension_activated_list.txt`의 항목 번호이다.

| 엑스텐션 | 역할·필요 조건 | 현행 목록 | localextensions.xml 판단 | 근거 |
|---|---|---|---|---|
| `commercewebservices` | 상품·사용자·장바구니·주문 등 공통 커머스 기능의 OCC 서버 | `2-14-4`에 기재 | 기본 API 진입점으로 유지·확인. 직접 선언이 없다면 의존성 로딩 여부를 확인하고 명시 관리할 수 있다. 이미 선언돼 있으면 중복 추가하지 않는다. | [S02][s02] [S08][s08] |
| `cmsocc` | CMS 페이지·컴포넌트를 Storefront 소비용 OCC로 조회 | 미기재 | 표준 CMS 기반 Storefront 사용 시 우선 추가 확인. 실제 미로딩이면 명시 추가한다. 수동 설치 시 XML에 추가한다는 공식 안내가 있다. | [S01][s01] [S03][s03] [S09][s09] |
| `b2bocc` | B2B 기능의 OCC 노출 | `2-5-3`에 기재 | B2B API 사용 시 유지·확인. Composable Storefront를 사용한다는 이유만으로 B2C 전용 사이트에까지 추가하는 것은 아니다. | [S02][s02] |
| `commercewebservicescommons` | Commerce Web Services 확장에 사용하는 공통 기능 | `2-14-5`에 기재 | 기존 구성을 유지한다. 하위 의존성으로 로드되는 경우 추가 명시가 일률 필수는 아니다. | [S02][s02] [S04][s04] [S05][s05] |
| `b2bwebservicescommons` | B2B Web Services 공통 DTO·리소스 | `2-5-5`에 기재 | 기존 B2B 구성을 유지한다. 직접·간접 의존성은 해당 업데이트 배포본의 `extensioninfo.xml`로 확인한다. | [S02][s02] [S05][s05] |
| `webservicescommons` | Web Services 공통 지원 | `2-37-3`에 `webservicescomons`로 기재 | 목록의 철자가 표준 이름과 다르므로 실제 이름·로딩을 확인한다. 문서상의 오기를 실제 설정 오류로 단정하지 않는다. 하위 의존성 여부를 확인한다. | [S02][s02] [S05][s05] |
| `authorizationserver` | OAuth 인증 서버 | Platform 목록에 기재 | 기본 구성·현행 로딩 확인 대상. 이미 로드되면 신규 명시 추가 불필요. | [S06][s06] [S07][s07] |
| `resourceserver` | 보호 API의 리소스 서버 인증 구성 | Platform 목록에 기재 | 위와 같음. | [S06][s06] |
| `oauth2commons` | 새 OAuth 구현의 공통 구성 | Platform 목록에 기재 | 위와 같음. JDK 21 환경에 구형 `oauth2`를 대신 추가하지 않는다. | [S06][s06] [S07][s07] |

### 4-2. cmswebservices가 이미 있어도 cmsocc를 조사해야 하는 이유

`cmsfacades`, `cmswebservices`, `cmsocc`는 별개의 엑스텐션이다. SAP WCMS 아키텍처는 `cmsocc`를 CMS 페이지·컴포넌트 조회용 OCC로, `cmsfacades`를 CMS 관련 로직으로, `cmswebservices`를 CMS 관련 REST 계층으로 설명한다. Composable Storefront는 CMS 콘텐츠를 백엔드에서 조회한다. [S01][s01] [S09][s09]

따라서 `2-36-4.cmsfacades`와 `2-36-5.cmswebservices`가 활성 목록에 있다는 사실만으로 **표준 Storefront용 CMS OCC API가 이미 활성화됐다고 판정할 수 없다.** `cmsocc`의 최종 로딩과 실제 `/cms/pages`, `/cms/components` 계열 API를 확인한다. 위 경로는 기본 OCC 경로와 사이트 식별자 뒤에 붙는 API 경로를 뜻한다. [S03][s03] [S10][s10]

### 4-3. 기능을 사용하는 경우 추가할 API

아래 항목은 모든 Composable Storefront의 공통 필수 목록이 아니다. 현행 업무 기능과 새 프런트엔드가 호출할 API를 대조해 선택한다.

| 기능·엑스텐션 | 현행 목록 | 추가 판단 | 근거 |
|---|---|---|---|
| Accelerator 관련 OCC: `acceleratorocc` | 미기재 | 사용하는 결제·체크아웃 API에 따라 추가한다. 예를 들어 공식 2211 API의 SOP 결제 및 merchant callback 설명은 `acceleratorocc`를 연결한다. 모든 사이트의 공통 필수라고 단정하지 않는다. | [S11][s11] [S12][s12] |
| 상담원 대행구매 ASM: `assistedservicewebservices` | 미기재. `assistedservicefacades`, `assistedserviceservices`, `assistedservicestorefront`는 기재 | Composable Storefront에서 ASM을 사용하면 추가 대상이다. SAP가 Requirements에 해당 엑스텐션을 명시한다. 발췌(Requirements 절): "ASM in composable storefront requires the following SAP Commerce Cloud extensions: assistedservicewebservices extension". 기존 JSP용 `assistedservicestorefront`만으로 대체하지 않는다.<br>현행에서 ASM을 쓰는지는 공식 문서가 판정 방법을 제시하지 않는다(이 조사의 추론). `assistedservice*`가 활성 목록에 있는 것만으로 단정하지 않고, `assistedservicestorefront`가 storefront에 설치되어 `AssistedServiceFilter`가 필터 체인에 등록되어 있는지(확인 필요)와 업무상 실제 사용 여부를 확인한다. | [S10][s10] |
| 고객문의: `customerticketingocc` | 미기재. `ticketsystem`, 관련 Backoffice는 기재 | Composable Storefront Customer Service 기능을 사용하면 해당 엑스텐션과 의존성이 필요하다. 관리 화면 활성 여부와 고객용 API 활성 여부를 구분한다. | [S13][s13] |
| 개인화: 기존 `personalizationwebservices` 등 | `2-23`에 서비스·파사드·Web Services 기재 | 기존 구성을 기반으로 프런트엔드 개인화 연동과 추가 필요 구성을 조사한다. 현행에 이미 있으므로 새 Storefront 공통 필수 추가 목록으로 반복 기재하지 않는다. | 현행 목록 및 [S17][s17]의 기능별 API 확인 기준 |
| 프로젝트 고유 API: 예를 들어 `mocc` | 해당 이름은 미기재 | 표준 OCC가 제공하지 않는 현행 기능을 새 API로 구현하는 경우에만 프로젝트용 OCC 엑스텐션을 생성·등록한다. `mocc`는 제안 이름이며 현재 존재를 확인한 이름이 아니다. | [S14][s14] |

고객쿠폰, 상품구성, PunchOut 등 추가 기능이 이행 범위에 들어오면 해당 기능 문서의 백엔드 Requirements를 별도 확인한다. 이 문서의 조건부 목록은 전체 선택 기능에 대한 전수 목록이 아니다. [S17][s17]

## 5. localextensions.xml에 반영할 예시

### 5-1. 제공된 활성 목록을 전제로 한 우선 검토 차이

실제 설정과 최종 로딩 목록에서 `cmsocc`가 빠져 있다면, 기존 `<extensions>` 안에 다음 항목을 추가한다.

```xml
<extension name="cmsocc"/>
```

이는 **현재 목록에서 확인된 기본 CMS API 구성의 추가 후보**이며, 모든 기능의 이행 차이를 이 한 줄로 확정하는 것은 아니다. 수동 등록 방법은 [S03][s03], 2211의 역할·API 존재는 [S09][s09] [S15][s15]로 확인했다. 수동 설치 문구를 직접 확인한 개별 문서는 2205이므로, 최종 하위 의존성은 사용 중인 `2211-jdk21.x` 배포본에서 검증한다.

### 5-2. 기본 API 진입점을 명시 관리하는 병합 예시

아래는 **기존 localextensions.xml 전체를 대체하는 파일이 아니라 병합할 구성 예시**이다. 검색 경로는 먼저 두고, 기존 선언과 중복하지 않는다. 현재의 커스텀·업무·관리 엑스텐션은 별도로 유지·검토한다. [S04][s04]

```xml
<hybrisconfig>
    <extensions>
        <!-- 기존 검색 경로가 있으면 중복하지 않는다. -->
        <path dir="${HYBRIS_BIN_DIR}"/>

        <!-- 공통 커머스 OCC: 현행 목록상 이미 활성 -->
        <extension name="commercewebservices"/>

        <!-- 표준 Storefront 소비용 CMS OCC: 누락 여부 확인 후 추가 -->
        <extension name="cmsocc"/>

        <!-- B2B API를 사용하는 프로젝트에서 유지·확인 -->
        <extension name="b2bocc"/>

        <!-- 그 밖의 기존 엑스텐션 선언은 원래 구성을 유지·검토 -->
    </extensions>
</hybrisconfig>
```

`b2bocc`나 프로젝트 OCC 엑스텐션의 의존성으로 `commercewebservices`가 이미 로드된다면 기술적으로 직접 선언이 중복 의미를 가질 수 있다. 이 예시는 **운영할 API 진입점을 설정에서 명확히 보여 주려는 제안**이며, 모든 행이 SAP의 별도 직접 등록 의무라는 의미는 아니다. 실제 의존성은 배포본을 기준으로 판단한다. [S05][s05] [S08][s08]

OAuth 3개는 이 예시에 신규 추가 대상으로 넣지 않았다. **기본 로딩을 끈 구성 등에서 실제 미로딩으로 확인된 경우에만** 다음 선언으로 보완할 수 있다. 현행 목록상 이미 활성이라면 다시 추가하지 않는다. [S05][s05] [S06][s06]

```xml
<extension name="authorizationserver"/>
<extension name="resourceserver"/>
<extension name="oauth2commons"/>
```

### 5-3. 기능별 선택 선언

다음 예시는 해당 기능을 쓰기로 결정한 항목만 기존 `<extensions>` 안에 반영한다.

```xml
<!-- 해당 Accelerator 결제 API 사용 시 -->
<extension name="acceleratorocc"/>

<!-- Composable Storefront ASM 사용 시 -->
<extension name="assistedservicewebservices"/>

<!-- Composable Storefront Customer Service 사용 시 -->
<extension name="customerticketingocc"/>
```

새 OCC 엑스텐션은 기존 AddOn을 JSP Storefront에 붙이는 방식과 구분한다. `cmsocc` 등을 도입하는 절차에 구형 `ant addoninstall`을 일률적으로 추가하지 않는다. SAP는 AddOn 기반 OCC v2 대신 extension 기반 구현을 권장한다. [S08][s08] [S18 (deprecated)][s18]

## 6. 일률적인 추가 대상으로 삼지 않는 항목

### 6-1. spartacussampledata

`spartacussampledata`는 Composable Storefront 참조 사이트용 샘플 데이터 변경·복제를 위한 엑스텐션이다. 기존 운영 사이트의 커머스 API와 CMS 데이터를 준비하는 방법을 이 샘플 엑스텐션 설치와 동일시하지 않는다.

SAP의 2205 Composable Storefront 설치 문서는 자체 데이터도 사용할 수 있다고 설명한다. 따라서 **기존 사이트를 이행하는 모든 프로젝트에서 `spartacussampledata`가 반드시 필요하다고 볼 수 없다.** 해당 문서의 샘플 스토어 필요 조건은 샘플 레시피 절차의 문맥이며 기존 사이트 전체에 대한 요구가 아니다. [S16][s16]

2211 Composable Storefront의 B2B Account Summaries 문서도 샘플 데이터 엑스텐션을 사용하지 않을 때 ImpEx로 구성하는 방법을 안내한다. 이는 해당 기능에 대한 구체적 예이며, 모든 기능의 데이터 변경이 같은 ImpEx로 해결된다는 의미는 아니다. [S20][s20]

이 문서는 샘플 데이터 엑스텐션을 기본 명시 등록 목록에서 제외한다. 이 결정이 **CMS 데이터 변경도 필요 없다는 뜻은 아니다.** 어떤 CMS 타입·페이지·슬롯·컴포넌트와 사이트 데이터를 조정할지는 `1-2-3.`과 `1-2-6.`에서 별도로 조사한다.

2205 설치 문서는 샘플 데이터의 성격을 확인하는 보조 근거로 사용했다. 그 문서의 시스템 초기화 명령과 구형 OAuth ImpEx를 기존 DB 및 JDK 21 환경에 그대로 적용하는 절차를 제안하는 것은 아니다.

### 6-2. 구형 OCC·JSP UI·테스트용 엑스텐션

- `oauth2`: 대상 JDK 21 트랙에서는 새 OAuth 3개 엑스텐션으로 대체되었다. 구형 설치 예제를 따라 다시 추가하지 않는다. [S06][s06] [S07][s07]
- `ycommercewebservices`, `cmsoccaddon`, `acceleratorwebservicesaddon`, `b2boccaddon`: 새 구성은 `commercewebservices`와 extension 기반 OCC를 기준으로 조사한다. 구형 OCC AddOn을 신규 구성의 기본 선택으로 삼지 않는다. [S02][s02] [S18 (deprecated)][s18]
- `yocc`: 프로젝트 OCC를 생성하기 위한 템플릿이다. 프로젝트 API가 필요할 때 생성한 `*occ` 엑스텐션을 등록한다. 템플릿 자체를 모든 프로젝트의 운영 필수로 등록하는 것은 아니다. [S14][s14]
- `commercewebservicestests`, `b2bocctests`, 그 밖의 `*occtests`: 테스트 수행 구성과 일반 운영 기능 구성을 구분한다. 현행에 포함돼 있다는 이유만으로 이번 조사에서 제거하지는 않는다. [S02][s02]
- 기존 JSP용 AddOn·Backoffice·SmartEdit: 현행 기능과 편집·관리 도구의 사용 여부에 따라 유지·이행을 판단한다. 새 Storefront API의 명시 추가 목록과 별도로 관리한다.

## 7. 엑스텐션 추가와 별도로 확인할 사항

이 절은 `1-2-1.`의 완료 조건과 후속 조사 항목을 구분하기 위한 것이다. 실제 적용·실행 결과는 아니다.

- 7-1. **최종 로딩 확인:** 실제 `localextensions.xml`의 검색 경로·자동 로딩 설정과 커스텀 `extensioninfo.xml`을 확인한다. `cmsocc` 미기재가 실제 미로딩인지 확정한다. 이번에는 SAP 설치본에 접근해 이 검증을 수행하지 않았다. [S04][s04] [S05][s05]
- 7-2. **API별 확인:** 기본 OCC의 상품·카트 API와 CMS 페이지·컴포넌트 API를 각각 확인한다. Swagger가 열리는 것만으로 모든 CMS·B2B·선택 기능 API의 준비를 입증하지 않는다. [S02][s02] [S09][s09]
- 7-3. **B2B 경로 설정:** `occ.rewrite.overlapping.paths.enabled`와 새 프런트엔드의 endpoint 설정을 맞춘다. 경로 충돌을 피하기 위한 설정이며 무조건 특정 값으로 변경하는 처방은 아니다. [S19][s19]
- 7-4. **JDK 21 OAuth 호환:** 새 구현의 JWT 및 지원 flow에 맞춰 클라이언트를 구성한다. 구형 password·implicit flow 예제를 그대로 사용하지 않는다. 엑스텐션 존재와 OAuth 클라이언트·프런트엔드 로그인 동작은 별도 확인 사항이다. [S06][s06] [S07][s07]
- 7-5. **CORS:** 브라우저가 호출하는 OCC·ASM 등 각 API의 허용 origin·method·header 구성을 확인한다. ASM 문서는 `assistedservicewebservices`의 별도 CORS 설정도 안내한다. 발췌(Configuring CORS 절): "The assistedservicewebservices extension requires CORS configuration." [S10][s10]
- 7-6. **데이터와 업무 로직:** 기존 CMS 콘텐츠가 새 프런트엔드의 컴포넌트와 맞는지, 기존 서비스·파사드의 커스텀 로직이 OCC 호출에서도 실행되는지 조사한다. 엑스텐션 활성만으로 확인되는 사항이 아니다.
- 7-7. **빌드·DB·CCv2:** 빌드는 `1-2-2.`, 데이터 변경은 `1-2-3.`, CCv2의 manifest 및 webapp 노출은 후속 항목에서 다룬다. 이 문서는 실제 빌드·DB 업데이트·배포 명령을 실행하지 않았다.

## 8. 1-2-1.에 적용할 정리 문안

> 2211-jdk21의 기존 활성 목록을 기준으로 commercewebservices와 B2B 사용 시 b2bocc의 로딩을 유지·확인한다. 표준 CMS 기반 Composable Storefront를 위해 cmsocc의 최종 로딩을 확인하고, 미로딩이면 localextensions.xml에 명시 추가한다. authorizationserver/resourceserver/oauth2commons는 기본 구성 및 현행 활성 여부를 확인하며 일률적인 신규 추가 대상으로 삼지 않는다. acceleratorocc, assistedservicewebservices, customerticketingocc 등은 사용하는 기능에 따라 추가한다. 하위 의존성은 검색 경로와 extensioninfo.xml의 자동 로딩을 확인하고 중복 나열하지 않는다. spartacussampledata는 기존 사이트 이행의 공통 필수로 삼지 않는다.

위 문안은 본 조사에 따른 적용 제안이며 SAP의 단일 설치 목록을 인용한 문장이 아니다. 근거와 조건은 앞 절을 따른다.

## 9. 커스텀 OCC를 만드는 방법 (학습 메모)

- 추가일: 2026-12-10
- 출처: SAP Learning의 영상 **「カスタムOCC Webサービスの開発」**(커스텀 OCC Web 서비스 개발)에서 배운 내용
- 관련: [SAP Learning 코스 링크 정리](../sap_learning/mastering-technical-essentials-commerce-cloud.md)

### 9-1. 배운 내용

표준 OCC가 제공하지 않는 API(4-3.의 `mocc` 같은 프로젝트 고유 API)는 **커스텀 OCC 엑스텐션**으로 만든다.

- **`extgen` 명령어를 실행하고 템플릿으로 `yocc` 엑스텐션을 지정하면 커스텀 OCC 엑스텐션의 기본 틀이 만들어진다.**
- `yocc`는 프로젝트 OCC를 만들기 위한 **템플릿**이다. 템플릿 자체를 등록하는 것이 아니라, 생성된 `*occ` 엑스텐션을 `localextensions.xml`에 등록한다(6-2. 참조). [S14][s14]

명령 예시는 다음과 같다. 영상 내용과 일반적인 `extgen` 사용법을 바탕으로 정리한 것으로, **실제 환경에서는 아직 실행해 보지 않았다.**

```powershell
cd <hybris>\bin\platform
.\setantenv.bat
ant extgen -Dinput.template=yocc -Dinput.name=mocc -Dinput.package=com.example.mocc
```

- `-D…` 인자를 생략하면 템플릿, 엑스텐션 이름, 패키지를 대화식으로 묻는다.
- SAP 문서는 `yocc`로 만든 엑스텐션의 이름이 `occ`로 끝나야 하고 `commercewebservices`에 의존한다고 설명한다(위 예의 `mocc`). [S14][s14]

### 9-2. 앞으로 더 알아봐야 할 것

아직 기본 틀을 만드는 방법까지만 확인했다. 아래 항목은 **추가 조사가 필요하다.**

- 9-2-1. `yocc`로 생성된 엑스텐션의 폴더·파일 구성과 각 파일의 역할
- 9-2-2. 생성한 엑스텐션의 `localextensions.xml` 등록과 빌드·기동 확인 방법
- 9-2-3. 새 API(엔드포인트) 추가 방법: Controller, WsDTO, DTO 매핑, Facade 호출
- 9-2-4. 생성된 API의 URL 경로와 기존 OCC(`commercewebservices`) Web 컨텍스트와의 통합 방식 [S08][s08]
- 9-2-5. 인증·권한(JDK 21의 새 OAuth 구현)과 CORS 설정 [S06][s06]
- 9-2-6. Swagger 등 API 문서 노출과 테스트 방법
- 9-2-7. Composable Storefront(Angular)에서 커스텀 API를 호출하는 방법
- 9-2-8. 현행 Accelerator 기능 중 커스텀 OCC로 만들어야 할 기능의 선별

## 10. SAP 공식 근거 URL과 적용 범위

모든 출처는 SAP Help Portal이다. 공식 문서로 근거를 확보한 항목에 대해 Q&A·블로그를 필수로 추가하지는 않았다. 개별 문서의 버전·적용 범위를 아래에 구분한다. 문서에 표시되는 라이브러리·패치 버전은 이후 갱신될 수 있으므로 실제 적용할 업데이트 릴리스와 대조한다.

| ID | 문서 | 버전·적용 범위 및 확인 내용 |
|---|---|---|
| [S01][s01] | About Composable Storefront | Composable Storefront 공식 소개. Commerce REST API를 통한 통신과 CMS 콘텐츠 사용. |
| [S02][s02] | Extensions and AddOns | Commerce 2211 전체 일람. commercewebservices·B2B OCC·공통 엑스텐션·테스트·구형 AddOn의 역할 확인. |
| [S03][s03] | cmsocc Extension | 개별 페이지는 Commerce 2205. CMS OCC 역할과 수동 설치 시 localextensions.xml 등록을 직접 명시. 2211은 S09·S15와 교차 확인. |
| [S04][s04] | Configuration Options in localextensions.xml | Commerce 2205 구성 문서. 검색 경로, 경로 자동 로딩, 명시 등록과 의존성 로딩 규칙. |
| [S05][s05] | Extension Dependencies | Commerce Cloud 2211. requires-extension 및 Platform 기본 의존성 처리. |
| [S06][s06] | Moving to the New OAuth Implementation | Commerce Cloud 2211 업데이트 가이드. OAuth 대체 3종, 기본 구성 포함, JWT 및 지원 인증 흐름. |
| [S07][s07] | OAuth Replacement | Commerce Cloud 2211 JDK 21 업데이트의 OAuth 교체와 password·implicit flow 미지원. |
| [S08][s08] | OCC Extension-Based Architecture | Commerce Cloud 2211. commercewebservices와 OCC 확장의 의존·Web 컨텍스트 통합 구조. |
| [S09][s09] | WCMS Module Architecture | Commerce Cloud 2211. cmsocc·cmsfacades·cmswebservices의 역할 구분. |
| [S10][s10] | Assisted Service Module | Composable Storefront 2211 가이드. ASM의 assistedservicewebservices 요구, JDK 21 인증 및 CORS, 상담원 그룹 `asagentgroup`의 OCC CMS 데이터 읽기 권한.<br>발췌(Granting CMS Permissions 절): "The asagentgroup user group needs specific rights to read CMS data from OCC." 1905.5 이상에서 새로 초기화하면 권한이 이미 있고, 그보다 오래된 버전에서 업그레이드했으면 ImpEx로 권한을 넣는다. CMS endpoint 이름은 이 페이지에 나오지 않음.<br>발췌(Requirements 절): "ASM in composable storefront requires the following SAP Commerce Cloud extensions:" 다음 목록에 "assistedservicewebservices extension" 하나만 있음. 발췌(Configuring CORS 절): "The assistedservicewebservices extension requires CORS configuration." `assistedservicefacades`, `assistedservicestorefront`와 현행 ASM 사용 여부의 판정 방법은 이 페이지에 나오지 않음(2026-12-18 확인) |
| [S11][s11] | acceleratorocc Extension | Accelerator 2211. Core Accelerator 기능의 OCC 노출 역할. |
| [S12][s12] | Commerce Webservices API | Commerce 2211 API. SOP 결제·merchant callback 설명과 acceleratorocc의 연결. 인증 예제를 JDK 21 OAuth 구성 근거로 사용하지 않음. |
| [S13][s13] | Customer Service | Composable Storefront 2211 가이드. Customer Service 사용 시 customerticketingocc 및 의존성 필요. |
| [S14][s14] | yocc Extension | 개별 페이지는 Commerce 2205. 프로젝트용 OCC 템플릿, 이름의 occ 접미사와 commercewebservices 의존성. |
| [S15][s15] | API Documentation for 2211-jdk21 Updates | JDK 21 트랙에서도 cmsocc와 cmswebservices가 별도 API로 제공되는지 확인. 최신·preview 열을 실제 적용 버전으로 혼동하지 않음. |
| [S16][s16] | Installing SAP Commerce Cloud 2205 for use with Composable Storefront | 본문 대상은 Commerce 2205. 샘플 레시피·spartacussampledata의 성격과 자체 데이터 사용 가능성만 보조 근거로 사용. |
| [S17][s17] | Complementary Products, Product Packs, and Services | Commerce Cloud 2211. Composable Storefront 버전 호환성과 기능별 API 제공 버전을 확인할 필요. |
| [S18 (deprecated)][s18] | Omni Commerce Connect | Commerce Cloud 2211. AddOn 기반 OCC v2의 deprecated 상태와 extension 기반 구현 권장. |
| [S19][s19] | Common Pitfalls in Transition to New OCC Extensions | Commerce Cloud 2211. B2B 경로 충돌과 occ.rewrite.overlapping.paths.enabled 등 이행 시 주의점. |
| [S20][s20] | B2B Account Summaries | Composable Storefront 2211 가이드. 해당 기능에서 spartacussampledata 미사용 시 ImpEx로 구성하는 대안. |

### 출처 URL

- S01: <https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/c9dcbd1ca0ec4219ac3c51b29c44625e.html>
- S02: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/8bc0c14886691014a0d4f274a720596f.html>
- S03: <https://help.sap.com/docs/PRODUCT_ID/9d346683b0084da2938be8a285c0c27a/b5a3f3e726424689867ecbbd7de22230.html>
- S04: <https://help.sap.com/docs/SAP_COMMERCE/b490bb4e85bc42a7aa09d513d0bcb18e/cce26d8ef435425fb9e054d91794148c.html>
- S05: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/20125f0eca6340dba918bda360e3cdfa/8bbf3a9d86691014aa4189bf3ac0eb88.html>
- S06: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/75d4c3895cb346008545900bffe851ce/d079f886cab647e5a0555e2cae8e4416.html>
- S07: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/251a1313585a498eb998c2f974f4f338/fb5dd1554b8247be98fe3cc728d09ea4.html>
- S08: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/d46d19516961438f8939718e87ed787b.html?locale=en-US>
- S09: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/4cf11877c72143419a948f06943c62d3.html>
- S10: <https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/eaef8c61b6d9477daf75bff9ac1b7eb4/8b02b85517af4804a6cc3743f54ead07.html>
- S11: <https://help.sap.com/docs/PRODUCT_ID/7e47d40a176d48ba914b50957d003804/bb335304972d47a2857b941741d3a3d3.html?locale=en-US&state=PRODUCTION&version=v2211>
- S12: <https://help.sap.com/doc/02b60a4c6e774a73aa55b15886d75016/2211/en-US/index.html>
- S13: <https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/7ecc65667bf34f19a2d4917fc18642f7.html>
- S14: <https://help.sap.com/docs/SAP_COMMERCE/9d346683b0084da2938be8a285c0c27a/9136088a207c4fc1bb5ec2b53c462b23.html>
- S15: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/89dcf2f41a1d4de98b439b4da0968603.html>
- S16: <https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/cfcf687ce2544bba9799aa6c8314ecd0/c71881990a354faa94172efdd9d2e7ca.html?locale=en-US>
- S17: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/24fc607154ce4317bdebf85dce87bf07.html>
- S18 (deprecated): <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8c19ab00866910148f87bf32d4a60d38.html?locale=en-US&q=occ>
- S19: <https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/106d919b1af34efe9e3744f841af11ec.html>
- S20: <https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/eaef8c61b6d9477daf75bff9ac1b7eb4/a8b666a8089b450c9a021e510230dab9.html>

[s01]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/c9dcbd1ca0ec4219ac3c51b29c44625e.html
[s02]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/8bc0c14886691014a0d4f274a720596f.html
[s03]: https://help.sap.com/docs/PRODUCT_ID/9d346683b0084da2938be8a285c0c27a/b5a3f3e726424689867ecbbd7de22230.html
[s04]: https://help.sap.com/docs/SAP_COMMERCE/b490bb4e85bc42a7aa09d513d0bcb18e/cce26d8ef435425fb9e054d91794148c.html
[s05]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/20125f0eca6340dba918bda360e3cdfa/8bbf3a9d86691014aa4189bf3ac0eb88.html
[s06]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/75d4c3895cb346008545900bffe851ce/d079f886cab647e5a0555e2cae8e4416.html
[s07]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/251a1313585a498eb998c2f974f4f338/fb5dd1554b8247be98fe3cc728d09ea4.html
[s08]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/d46d19516961438f8939718e87ed787b.html?locale=en-US
[s09]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/e1391e5265574bfbb56ca4c0573ba1dc/4cf11877c72143419a948f06943c62d3.html
[s10]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/eaef8c61b6d9477daf75bff9ac1b7eb4/8b02b85517af4804a6cc3743f54ead07.html
[s11]: https://help.sap.com/docs/PRODUCT_ID/7e47d40a176d48ba914b50957d003804/bb335304972d47a2857b941741d3a3d3.html?locale=en-US&state=PRODUCTION&version=v2211
[s12]: https://help.sap.com/doc/02b60a4c6e774a73aa55b15886d75016/2211/en-US/index.html
[s13]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/6c7b98dbe68f4a508cac17a207182f4c/7ecc65667bf34f19a2d4917fc18642f7.html
[s14]: https://help.sap.com/docs/SAP_COMMERCE/9d346683b0084da2938be8a285c0c27a/9136088a207c4fc1bb5ec2b53c462b23.html
[s15]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/89dcf2f41a1d4de98b439b4da0968603.html
[s16]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/cfcf687ce2544bba9799aa6c8314ecd0/c71881990a354faa94172efdd9d2e7ca.html?locale=en-US
[s17]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/12be4ac419604b01aabb1adeb2c4c8a2/24fc607154ce4317bdebf85dce87bf07.html
[s18]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/8c19ab00866910148f87bf32d4a60d38.html?locale=en-US&q=occ
[s19]: https://help.sap.com/docs/SAP_COMMERCE_CLOUD_PUBLIC_CLOUD/3476714bba0b4cb9b3eb58c270e44439/106d919b1af34efe9e3744f841af11ec.html
[s20]: https://help.sap.com/docs/SAP_COMMERCE_COMPOSABLE_STOREFRONT/eaef8c61b6d9477daf75bff9ac1b7eb4/a8b666a8089b450c9a021e510230dab9.html
