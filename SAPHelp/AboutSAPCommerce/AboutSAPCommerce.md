# About SAP Commerce (SAP Commerce 2011) — 학습 노트

- 원문: [About SAP Commerce | SAP Help Portal](https://help.sap.com/docs/SAP_COMMERCE/b490bb4e85bc42a7aa09d513d0bcb18e/8b4a4aef86691014bedcc13955d2ca4e.html?locale=en-US&version=2011)
- 버전: 2011 (Out of Maintenance — 메인스트림 유지보수 종료 버전)
- 경로: Home > SAP Commerce > About SAP Commerce
- 정리일: 2026-12-03

> 원문을 그대로 옮기지 않고 한국어로 요약·정리한 노트입니다. 정확한 문구는 위 원문 링크를 참고하세요.

---

## 1. 페이지 본문 요약

### 개요

SAP Commerce는 상품 정보 같은 데이터를 한곳에서 체계적으로 관리합니다. 그 데이터를 여러 커뮤니케이션 채널로 일관되고 효율적으로 전파하기 위한 플랫폼입니다. 그 결과 기업은 여러 유통 채널(웹, 모바일, 매장 등)에서 상품을 판매할 수 있습니다. 이를 **옴니채널**이라고 합니다.

### 본문 카드 3개

| 카드 | 내용 요약 | 링크 대상 |
|---|---|---|
| **SAP Commerce Security** | 구현·배포 단계에서 애플리케이션 보안을 어떻게 관리하는지 다룸 | SAP Commerce Security |
| **Extensions** | 익스텐션이라는 모듈 단위로 SAP Commerce에 새 기능을 추가하는 유연한 모듈 구조 | Extension Concept |
| **AddOns** | 스토어프론트 프론트엔드 파일을 직접 수정하지 않고 SAP Commerce Accelerator 기능을 확장하는 방식 | AddOn Concept |

---

## 2. 왼쪽 목차 (전체 펼침)

```
About SAP Commerce
├─ 1. SAP Commerce Architecture
│  ├─ 1.1 Extension Concept
│  │  ├─ 1.1.1 About Extensions
│  │  │  ├─ 1.1.1.1 Extension Components
│  │  │  │  ├─ 1.1.1.1.1 External Libraries
│  │  │  │  ├─ 1.1.1.1.2 External Dependencies
│  │  │  │  └─ 1.1.1.1.3 JUnit Tests
│  │  │  ├─ 1.1.1.2 Extension Configurations
│  │  │  ├─ 1.1.1.3 Extension Dependencies
│  │  │  └─ 1.1.1.4 Jalo-Logic-Free Extension
│  │  │     └─ 1.1.1.4.1 Migrating to Jalo-Logic-Free Extension
│  │  ├─ 1.1.2 Installation Based on Specified Extensions
│  │  │  ├─ 1.1.2.1 Configuration Options in localextensions.xml
│  │  │  │  └─ 1.1.2.1.1 Specifying Required Extensions One by One
│  │  │  ├─ 1.1.2.2 Ant Command Line Options
│  │  │  ├─ 1.1.2.3 Lazy Loading
│  │  │  ├─ 1.1.2.4 Build Console Output
│  │  │  └─ 1.1.2.5 localextensions.xml Modifications if Build Fails
│  │  └─ 1.1.3 Creating a New Extension
│  │     ├─ 1.1.3.1 Available Extension Templates
│  │     ├─ 1.1.3.2 Modulegen
│  │     ├─ 1.1.3.3 Creating Web Applications
│  │     ├─ 1.1.3.4 Building Extensible Web Applications
│  │     ├─ 1.1.3.5 Modifying Lists and Maps in Spring Context
│  │     │  ├─ 1.1.3.5.1 ListMergeDirective
│  │     │  ├─ 1.1.3.5.2 MapMergeDirective
│  │     │  ├─ 1.1.3.5.3 ModifableConfigurablePopulator
│  │     │  └─ 1.1.3.5.4 ModifyPopulatorList
│  │     └─ 1.1.3.6 Setting the Web Application of an Extension
│  └─ 1.2 AddOn Concept
│     ├─ 1.2.1 Creating AddOns
│     ├─ 1.2.2 Copying Files Between an AddOn and a Target Storefront
│     ├─ 1.2.3 Installing an AddOn for a Specific Storefront
│     ├─ 1.2.4 Uninstalling an AddOn for a Specific Storefront
│     └─ 1.2.5 Customizing the Storefront Using an AddOn
│        ├─ 1.2.5.1 Customizing the Home Page
│        ├─ 1.2.5.2 Customizing the Header and Footer
│        ├─ 1.2.5.3 Adding a New Page to the My Account Area
│        ├─ 1.2.5.4 Customizing the Category Page
│        ├─ 1.2.5.5 Customizing the Product Details Pages
│        ├─ 1.2.5.6 Customizing the Order Details Page
│        ├─ 1.2.5.7 Customizing the Mini Cart
│        ├─ 1.2.5.8 Customizing the Cart Page
│        ├─ 1.2.5.9 Customizing the Checkout Registration/Login Process
│        ├─ 1.2.5.10 Customizing the Account - Payment Page
│        ├─ 1.2.5.11 Overwriting an Existing Email Template
│        ├─ 1.2.5.12 Customizing the Bundle Guided Selling Pages
│        └─ 1.2.5.13 Customizing the Product Results Page
└─ 2. Configuring SAP Commerce
   ├─ 2.1 Configuring the Behavior of SAP Commerce
   ├─ 2.2 Configuration Templates
   ├─ 2.3 Configuration Properties
   ├─ 2.4 SAP Commerce Runtime and Optional Configuration
   ├─ 2.5 Updating Configuration Settings at Runtime
   └─ 2.6 Character Encoding of Property Files
```

---

## 3. 의미 정리 (함께 읽으며 파악한 내용)

- 이 문서는 **Architecture(구조)**와 **Configuring(설정)** 두 축으로 구성된다.
- **Extension**: SAP Commerce의 기본 구성 단위. `localextensions.xml`에 지정된 익스텐션만 빌드·로딩된다.
  - 각 익스텐션은 구성요소(lib, 외부 의존성, 테스트), 설정, 익스텐션 간 의존관계를 가진다.
- **AddOn**: 특수한 익스텐션. 스토어프론트 파일을 직접 고치지 않고, 대상 스토어프론트로 파일을 복사하는 방식으로 화면과 기능을 확장한다.
- **Configuring**: `*.properties` 기반 설정 체계. 템플릿, 프로퍼티, 런타임 중 변경, 인코딩 등을 다룬다.

### 이 저장소 도구와의 연결

| 도움말 항목 | 관련 도구 |
|---|---|
| Extension Dependencies | `javaTool/extension-analyzer` (dependencies.csv) |
| Installation Based on Specified Extensions / localextensions.xml | `javaTool/extension-resource-analyzer` (selection_status 등) |
| Modifying Lists and Maps in Spring Context | `sap-commerce-spring-context-analyzer` |
