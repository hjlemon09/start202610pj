## 목표

sap commerce cloud accelerator 2211 jdk21 에서 운영되고있는 현행 웹프로그램을 composable storefront로 이행하기로 합니다.

## 이행대상 extension의 선정

`bin/custom/` 하위의 extension 중에서, 아래 (1), (2) 중 하나라도 해당사항이 있는 것

- (1) accelerator ui 혹은 비추천 occ를 이유로 deprecated된 extension과 의존관계에 있는 것
- (2) storefront extension과 의존관계에 있는 것

accelerator ui 혹은 비추천 occ를 이유로 deprecated된 표준 extension 중에서 `bin/custom` 안의 extension과 의존관계에 있는 것:

1. acceleratorstorefrontcommons
2. addonsupport
3. assistedservicestorefront
4. commerceorgaddon
5. selectivecartsplitlistaddon

## 이행에 따른 영향 조사 범위

이행 대상 커스텀 extension에서 직접 또는 간접적으로 사용하는 SAP 표준 extension의 리소스도 영향 조사 대상에 포함합니다.

특히 deprecated된 표준 extension의 비활성화 또는 요청 처리 경로의 변경으로 인해 이행 후 실행되지 않게 되는 기능을 파악하고, 해당 기능을 사용하는 업무에 미치는 영향을 조사합니다.

이행 후에도 필요한 기능은 대체 가능한 SAP 표준 기능이 있는지 확인합니다. 표준 기능으로 대체할 수 없는 부분은 별도의 이행 방법을 검토합니다.

SAP 표준 extension의 소스는 조사 대상에 포함하되 직접 수정하지 않는 것을 원칙으로 합니다.

## 비공유 표시 `/** ... **/`

`/**`와 `**/`로 감싼 내용은 공유하지 않는 정보입니다. 한국어 파일에만 적고, 일본어 번역본(`_ja.md`)에는 넣지 않습니다.

한 줄인 경우:

```markdown
/** 공유하지 않는 내용 **/
```

여러 줄인 경우:

```markdown
/**
- 공유하지 않는 내용 1
- 공유하지 않는 내용 2
**/
```

- `/**` 뒤와 `**/` 앞에는 공백이나 줄바꿈을 넣습니다. 붙여 쓰면 미리보기에서 `**`가 사라지고 굵은 글씨로 보입니다.
- 여러 줄은 줄마다 표시하지 않고 한 번에 감쌉니다.
- `/my-company/**` 같은 경로와 코드 블록 안의 주석은 비공유 표시로 보지 않습니다.
