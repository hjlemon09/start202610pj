Option Explicit

Private Const UTF8_CODE_PAGE As Long = 65001
Private Const CP932_CODE_PAGE As Long = 932
Private Const MAX_EXCEL_COLUMNS As Long = 16384

Public Sub ImportCsvFilesAsSheets()

    Dim targetWorkbook As Workbook
    Dim folderPath As String
    Dim fileSystem As Object
    Dim targetFolder As Object
    Dim currentFile As Object
    Dim newWorksheet As Worksheet
    Dim queryTable As QueryTable
    Dim sheetName As String
    Dim codePage As Long
    Dim columnTypes As Variant
    Dim importedCount As Long

    Dim previousCalculation As XlCalculation
    Dim previousScreenUpdating As Boolean
    Dim previousEnableEvents As Boolean
    Dim previousDisplayAlerts As Boolean

    On Error GoTo ErrorHandler

    Set targetWorkbook = ActiveWorkbook

    If targetWorkbook Is Nothing Then
        MsgBox "No active workbook was found.", vbExclamation
        Exit Sub
    End If

    folderPath = SelectFolder()

    If Len(folderPath) = 0 Then
        Exit Sub
    End If

    previousCalculation = Application.Calculation
    previousScreenUpdating = Application.ScreenUpdating
    previousEnableEvents = Application.EnableEvents
    previousDisplayAlerts = Application.DisplayAlerts

    Application.ScreenUpdating = False
    Application.EnableEvents = False
    Application.DisplayAlerts = False
    Application.Calculation = xlCalculationManual
    Application.StatusBar = "Preparing CSV import..."

    Set fileSystem = CreateObject("Scripting.FileSystemObject")
    Set targetFolder = fileSystem.GetFolder(folderPath)

    columnTypes = CreateTextColumnTypes()

    For Each currentFile In targetFolder.Files

        If LCase$(fileSystem.GetExtensionName(currentFile.Name)) = "csv" Then

            Application.StatusBar = _
                "Importing " & CStr(importedCount + 1) & ": " & currentFile.Name

            sheetName = CreateUniqueSheetName( _
                fileSystem.GetBaseName(currentFile.Name), _
                targetWorkbook)

            Set newWorksheet = targetWorkbook.Worksheets.Add( _
                After:=targetWorkbook.Sheets(targetWorkbook.Sheets.Count))

            newWorksheet.Name = sheetName

            ' Format every cell as text before importing the CSV file.
            newWorksheet.Cells.NumberFormat = "@"

            codePage = DetectFileCodePage(CStr(currentFile.Path))

            Set queryTable = newWorksheet.QueryTables.Add( _
                Connection:="TEXT;" & CStr(currentFile.Path), _
                Destination:=newWorksheet.Range("A1"))

            With queryTable
                .Name = CreateQueryName(sheetName)
                .FieldNames = True
                .RowNumbers = False
                .FillAdjacentFormulas = False
                .PreserveFormatting = True
                .RefreshOnFileOpen = False
                .RefreshStyle = xlOverwriteCells
                .SavePassword = False
                .SaveData = True
                .AdjustColumnWidth = True
                .RefreshPeriod = 0
                .TextFilePromptOnRefresh = False
                .TextFilePlatform = codePage
                .TextFileStartRow = 1
                .TextFileParseType = xlDelimited
                .TextFileTextQualifier = xlTextQualifierDoubleQuote
                .TextFileConsecutiveDelimiter = False
                .TextFileTabDelimiter = False
                .TextFileSemicolonDelimiter = False
                .TextFileCommaDelimiter = True
                .TextFileSpaceDelimiter = False
                .TextFileTrailingMinusNumbers = True
                .TextFileColumnDataTypes = columnTypes
                .Refresh BackgroundQuery:=False
            End With

            queryTable.Delete
            Set queryTable = Nothing

            importedCount = importedCount + 1

        End If

    Next currentFile

CleanExit:

    Application.StatusBar = False
    Application.ScreenUpdating = previousScreenUpdating
    Application.EnableEvents = previousEnableEvents
    Application.DisplayAlerts = previousDisplayAlerts
    Application.Calculation = previousCalculation

    If Err.Number = 0 Then

        If importedCount = 0 Then
            MsgBox "No CSV files were found in the selected folder.", vbInformation
        Else
            MsgBox CStr(importedCount) & " CSV file(s) were imported.", vbInformation
        End If

    End If

    Exit Sub

ErrorHandler:

    Dim errorMessage As String

    errorMessage = _
        "CSV import failed." & vbCrLf & vbCrLf & _
        "Error number: " & CStr(Err.Number) & vbCrLf & _
        "Error description: " & Err.Description

    On Error Resume Next

    If Not queryTable Is Nothing Then
        queryTable.Delete
    End If

    Application.StatusBar = False
    Application.ScreenUpdating = previousScreenUpdating
    Application.EnableEvents = previousEnableEvents
    Application.DisplayAlerts = previousDisplayAlerts
    Application.Calculation = previousCalculation

    On Error GoTo 0

    MsgBox errorMessage, vbCritical

End Sub

Private Function SelectFolder() As String

    Dim folderDialog As FileDialog

    Set folderDialog = Application.FileDialog(msoFileDialogFolderPicker)

    With folderDialog
        .Title = "Select a folder containing CSV files"
        .AllowMultiSelect = False

        If .Show <> -1 Then
            SelectFolder = vbNullString
            Exit Function
        End If

        SelectFolder = .SelectedItems(1)
    End With

End Function

Private Function CreateTextColumnTypes() As Variant

    Dim dataTypes() As Integer
    Dim columnIndex As Long

    ReDim dataTypes(1 To MAX_EXCEL_COLUMNS)

    For columnIndex = 1 To MAX_EXCEL_COLUMNS
        dataTypes(columnIndex) = xlTextFormat
    Next columnIndex

    CreateTextColumnTypes = dataTypes

End Function

Private Function DetectFileCodePage(ByVal filePath As String) As Long

    Dim fileNumber As Integer
    Dim fileLength As Long
    Dim fileBytes() As Byte

    On Error GoTo UseDefaultCodePage

    fileLength = FileLen(filePath)

    If fileLength = 0 Then
        DetectFileCodePage = UTF8_CODE_PAGE
        Exit Function
    End If

    ReDim fileBytes(0 To fileLength - 1)

    fileNumber = FreeFile

    Open filePath For Binary Access Read As #fileNumber
    Get #fileNumber, , fileBytes
    Close #fileNumber

    If HasUtf8Bom(fileBytes) Then
        DetectFileCodePage = UTF8_CODE_PAGE
    ElseIf IsValidUtf8(fileBytes) Then
        DetectFileCodePage = UTF8_CODE_PAGE
    Else
        DetectFileCodePage = CP932_CODE_PAGE
    End If

    Exit Function

UseDefaultCodePage:

    On Error Resume Next

    If fileNumber > 0 Then
        Close #fileNumber
    End If

    On Error GoTo 0

    DetectFileCodePage = CP932_CODE_PAGE

End Function

Private Function HasUtf8Bom(ByRef fileBytes() As Byte) As Boolean

    If UBound(fileBytes) < 2 Then
        HasUtf8Bom = False
        Exit Function
    End If

    HasUtf8Bom = _
        fileBytes(0) = &HEF And _
        fileBytes(1) = &HBB And _
        fileBytes(2) = &HBF

End Function

Private Function IsValidUtf8(ByRef fileBytes() As Byte) As Boolean

    Dim byteIndex As Long
    Dim finalIndex As Long
    Dim firstByte As Long
    Dim secondByte As Long
    Dim thirdByte As Long
    Dim fourthByte As Long

    finalIndex = UBound(fileBytes)
    byteIndex = LBound(fileBytes)

    Do While byteIndex <= finalIndex

        firstByte = fileBytes(byteIndex)

        If firstByte <= &H7F Then

            byteIndex = byteIndex + 1

        ElseIf firstByte >= &HC2 And firstByte <= &HDF Then

            If byteIndex + 1 > finalIndex Then
                IsValidUtf8 = False
                Exit Function
            End If

            secondByte = fileBytes(byteIndex + 1)

            If Not IsUtf8ContinuationByte(secondByte) Then
                IsValidUtf8 = False
                Exit Function
            End If

            byteIndex = byteIndex + 2

        ElseIf firstByte >= &HE0 And firstByte <= &HEF Then

            If byteIndex + 2 > finalIndex Then
                IsValidUtf8 = False
                Exit Function
            End If

            secondByte = fileBytes(byteIndex + 1)
            thirdByte = fileBytes(byteIndex + 2)

            If Not IsUtf8ContinuationByte(secondByte) Or _
               Not IsUtf8ContinuationByte(thirdByte) Then

                IsValidUtf8 = False
                Exit Function

            End If

            If firstByte = &HE0 And secondByte < &HA0 Then
                IsValidUtf8 = False
                Exit Function
            End If

            If firstByte = &HED And secondByte >= &HA0 Then
                IsValidUtf8 = False
                Exit Function
            End If

            byteIndex = byteIndex + 3

        ElseIf firstByte >= &HF0 And firstByte <= &HF4 Then

            If byteIndex + 3 > finalIndex Then
                IsValidUtf8 = False
                Exit Function
            End If

            secondByte = fileBytes(byteIndex + 1)
            thirdByte = fileBytes(byteIndex + 2)
            fourthByte = fileBytes(byteIndex + 3)

            If Not IsUtf8ContinuationByte(secondByte) Or _
               Not IsUtf8ContinuationByte(thirdByte) Or _
               Not IsUtf8ContinuationByte(fourthByte) Then

                IsValidUtf8 = False
                Exit Function

            End If

            If firstByte = &HF0 And secondByte < &H90 Then
                IsValidUtf8 = False
                Exit Function
            End If

            If firstByte = &HF4 And secondByte > &H8F Then
                IsValidUtf8 = False
                Exit Function
            End If

            byteIndex = byteIndex + 4

        Else

            IsValidUtf8 = False
            Exit Function

        End If

    Loop

    IsValidUtf8 = True

End Function

Private Function IsUtf8ContinuationByte(ByVal byteValue As Long) As Boolean

    IsUtf8ContinuationByte = _
        byteValue >= &H80 And byteValue <= &HBF

End Function

Private Function CreateUniqueSheetName( _
    ByVal sourceName As String, _
    ByVal targetWorkbook As Workbook) As String

    Dim baseName As String
    Dim candidateName As String
    Dim suffix As String
    Dim sequenceNumber As Long
    Dim availableLength As Long

    baseName = SanitizeSheetName(sourceName)

    If Len(baseName) = 0 Then
        baseName = "CSV"
    End If

    If Len(baseName) > 31 Then
        baseName = Left$(baseName, 31)
    End If

    candidateName = baseName
    sequenceNumber = 2

    Do While SheetExists(candidateName, targetWorkbook)

        suffix = "_" & CStr(sequenceNumber)
        availableLength = 31 - Len(suffix)

        candidateName = Left$(baseName, availableLength) & suffix
        sequenceNumber = sequenceNumber + 1

    Loop

    CreateUniqueSheetName = candidateName

End Function

Private Function SanitizeSheetName(ByVal sourceName As String) As String

    Dim invalidCharacters As Variant
    Dim currentCharacter As Variant
    Dim resultName As String

    invalidCharacters = Array("\", "/", ":", "*", "?", "[", "]")
    resultName = Trim$(sourceName)

    For Each currentCharacter In invalidCharacters
        resultName = Replace$(resultName, CStr(currentCharacter), "_")
    Next currentCharacter

    resultName = Replace$(resultName, vbCr, "_")
    resultName = Replace$(resultName, vbLf, "_")
    resultName = Replace$(resultName, vbTab, "_")

    Do While Len(resultName) > 0 And Left$(resultName, 1) = "'"
        resultName = Mid$(resultName, 2)
    Loop

    Do While Len(resultName) > 0 And Right$(resultName, 1) = "'"
        resultName = Left$(resultName, Len(resultName) - 1)
    Loop

    SanitizeSheetName = resultName

End Function

Private Function SheetExists( _
    ByVal sheetName As String, _
    ByVal targetWorkbook As Workbook) As Boolean

    Dim targetSheet As Object

    On Error Resume Next
    Set targetSheet = targetWorkbook.Sheets(sheetName)
    On Error GoTo 0

    SheetExists = Not targetSheet Is Nothing

End Function

Private Function CreateQueryName(ByVal sheetName As String) As String

    Dim queryName As String

    queryName = "CsvImport_" & sheetName

    queryName = Replace$(queryName, " ", "_")
    queryName = Replace$(queryName, ".", "_")
    queryName = Replace$(queryName, "-", "_")
    queryName = Replace$(queryName, "'", "_")

    If Len(queryName) > 200 Then
        queryName = Left$(queryName, 200)
    End If

    CreateQueryName = queryName

End Function
