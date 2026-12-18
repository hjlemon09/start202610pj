1.1.9.내용다듬기
- 결국 개별판단으로 된다고 했을 때, overlaps.csv에서 아래 조건으로 필터링해서 도출되는 결과를 보고, occ에서는 더이상 사용되지 않는 혹은 occ고유의 이행방법이 필요한 .java파일을 구분해낼 수 밖에 없다고 생각함.
  - match=TRUE
  - file_extension=java
  - dependency_extension_relative_dir이 bin/modules로 시작함
- 예를들어 overlap_file_name이 xxxForm.java 인경우 이것은 반드시 다른 방법을 찾아야만함.
  - Filter, Controller, ControllerHandler, xxxHandler, xxxComponentController, Interceptor도 마찬가지.
- 또한 전부의 파일에 대해 안에서 session을 다루고 있는지 검사함.

extension-resource-overlap-analyzer를 이용하여 영향범위에 있는 bin/modules의 엑스텐션찾는 자바툴만들기
