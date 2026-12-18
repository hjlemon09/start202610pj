Option Explicit

Public Sub ExportActiveSheetToCSV_UTF8()
    ' Exports ONLY the active sheet to a UTF-8 CSV file (with BOM).
    ' File name format: <SanitizedSheetName>_yyyymmddhhmmss.csv
    '
    ' Rules:
    ' - Empty Excel cell -> "" (quoted empty string)
    '   (Formula result "" is treated the same: "")
    ' - Exact text markers (trimmed):
    '     << NULL >>
    '     [U+00AB] NULL [U+00BB]  (U+00AB U+0020 N U L L U+0020 U+00BB)
    '   -> empty CSV field (no quotes)
    ' - If ALL columns in a row would be output as "" (quoted empty string),
    '   that row is skipped (not written).
    ' - RFC4180 quoting: fields containing comma, quote, CR, or LF are quoted,
    '   and internal quotes are doubled.

    Dim wb As Workbook
    Dim ws As Worksheet
    Dim outFolder As String
    Dim filePath As String
    Dim lastRow As Long, lastCol As Long
    Dim arr As Variant
    Dim r As Long, c As Long
    Dim sb As String
    Dim lineBuf As String
    Dim baseName As String

    Dim field As String
    Dim isAllQuotedEmpty As Boolean

    Set wb = ThisWorkbook
    Set ws = ActiveSheet

    ' Ensure workbook is saved so path is available
    outFolder = wb.Path
    If Len(outFolder) = 0 Then
        MsgBox "Please save the workbook first. Output folder cannot be determined.", vbExclamation
        Exit Sub
    End If

    ' Find used rectangle of the active sheet; exit if empty
    If Not GetUsedRect(ws, lastRow, lastCol) Then
        MsgBox "The active sheet appears to be empty. Nothing to export.", vbInformation
        Exit Sub
    End If

    ' Read used range into a 2D array for speed
    arr = ws.Range(ws.Cells(1, 1), ws.Cells(lastRow, lastCol)).Value2

    ' Build CSV text in memory
    sb = ""
    For r = 1 To UBound(arr, 1)
        lineBuf = ""
        isAllQuotedEmpty = True

        For c = 1 To UBound(arr, 2)
            field = CsvField(arr(r, c))

            ' Row skip rule: skip only if ALL fields are quoted empty string ("")
            If field <> """" & """" Then
                isAllQuotedEmpty = False
            End If

            If c = 1 Then
                lineBuf = field
            Else
                lineBuf = lineBuf & "," & field
            End If
        Next c

        If Not isAllQuotedEmpty Then
            sb = sb & lineBuf & vbCrLf
        End If
    Next r

    ' Compose safe file name: <SanitizedSheetName>_yyyymmddhhmmss.csv
    baseName = SanitizeFileName(ws.Name) & "_" & Format(Now, "yyyymmddhhnnss") & ".csv"
    filePath = outFolder & "\" & baseName

    ' Write UTF-8 (with BOM) using ADODB.Stream (late binding; no reference required)
    WriteText_UTF8 filePath, sb

    MsgBox "CSV export completed:" & vbCrLf & filePath, vbInformation
End Sub

' ---------- Helpers ----------

Private Function GetUsedRect(ByVal ws As Worksheet, ByRef lastRow As Long, ByRef lastCol As Long) As Boolean
    ' Finds the last used row/column. Returns False if the sheet has no content.
    Dim rng As Range

    On Error Resume Next
    Set rng = ws.Cells.Find(What:="*", LookIn:=xlFormulas, LookAt:=xlPart, _
                            SearchOrder:=xlByRows, SearchDirection:=xlPrevious, MatchCase:=False)
    On Error GoTo 0

    If rng Is Nothing Then
        GetUsedRect = False
        Exit Function
    End If
    lastRow = rng.Row

    On Error Resume Next
    Set rng = ws.Cells.Find(What:="*", LookIn:=xlFormulas, LookAt:=xlPart, _
                            SearchOrder:=xlByColumns, SearchDirection:=xlPrevious, MatchCase:=False)
    On Error GoTo 0

    lastCol = rng.Column
    GetUsedRect = (lastRow > 0 And lastCol > 0)
End Function

Private Function GetNullTokenAngle() As String
    ' Builds [U+00AB] NULL [U+00BB] using Unicode code points:
    ' U+00AB U+0020 U+004E U+0055 U+004C U+004C U+0020 U+00BB
    GetNullTokenAngle = ChrW(&H00AB) & " NULL " & ChrW(&H00BB)
End Function

Private Function CsvField(ByVal v As Variant) As String
    ' Converts a single cell value to a CSV-safe field.
    ' Rules:
    '   - Empty cell -> "" (quoted empty string)
    '   - Exact markers (trimmed) "<< NULL >>" or "[U+00AB] NULL [U+00BB]" -> empty field (no quotes)
    ' Quoting:
    '   - If value contains comma, double-quote, CR or LF, wrap with quotes and double internal quotes.

    Dim s As String
    Dim t As String
    Dim nullAngle As String

    nullAngle = GetNullTokenAngle()

    ' Empty cell -> "" (quoted empty string)
    If IsError(v) Then
        CsvField = """" & """"   ' ""
        Exit Function
    ElseIf IsEmpty(v) Then
        CsvField = """" & """"   ' ""
        Exit Function
    End If

    s = CStr(v)

    ' Formula result "" -> "" (quoted empty string)
    If Len(s) = 0 Then
        CsvField = """" & """"   ' ""
        Exit Function
    End If

    ' NULL markers (trimmed) -> empty field (no quotes)
    t = Trim$(s)
    If t = "<< NULL >>" Or t = nullAngle Then
        CsvField = ""            ' empty field
        Exit Function
    End If

    ' RFC4180 quoting
    If (InStr(s, ",") > 0) Or (InStr(s, """") > 0) Or (InStr(s, vbCr) > 0) Or (InStr(s, vbLf) > 0) Then
        s = Replace$(s, """", """""""") ' escape quotes by doubling them
        s = """" & s & """"
    End If

    CsvField = s
End Function

Private Sub WriteText_UTF8(ByVal filePath As String, ByVal content As String)
    ' Writes text as UTF-8 with BOM using ADODB.Stream via late binding.
    Const adTypeText As Long = 2
    Const adSaveCreateOverWrite As Long = 2

    Dim stm As Object
    Set stm = CreateObject("ADODB.Stream")
    With stm
        .Type = adTypeText
        .Mode = 3              ' adModeReadWrite
        .Open
        .Charset = "utf-8"     ' UTF-8 with BOM
        .WriteText content
        .SaveToFile filePath, adSaveCreateOverWrite
        .Close
    End With
    Set stm = Nothing
End Sub

Private Function SanitizeFileName(ByVal s As String) As String
    ' Replaces invalid filename characters with underscore.
    Dim badChars As Variant, i As Long
    badChars = Array("\", "/", ":", "*", "?", """", "<", ">", "|")
    For i = LBound(badChars) To UBound(badChars)
        s = Replace$(s, CStr(badChars(i)), "_")
    Next i
    SanitizeFileName = s
End Function
