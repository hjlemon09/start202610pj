Option Explicit

' =========================================
' ImportCsv_AllText (NULL vs "" aware, keep strings as-is)
'
' Token for unquoted empty fields:
'   << NULL >>
'   U+00AB U+0020 U+004E U+0055 U+004C U+004C U+0020 U+00BB
'
' Rules:
' 1) Unquoted empty field (a,,b) => << NULL >>
' 2) Quoted empty string (a,"",b) => keep empty ("")
' 3) Otherwise, keep as STRING (e.g., 00 -> "00", 00123 -> "00123")
' 4) Missing tail columns => treated as unquoted empty => << NULL >>
'
' Row skip rule:
' - If ALL imported columns in a row are exactly "<< NULL >>", skip that row (do not output)
'
' Notes:
' - QueryTable is NOT used; CSV is parsed manually (quote-aware, handles escaped quotes "").
' - All destination cells are formatted as TEXT ("@") before writing.
' - Encoding is chosen by user: UTF-8 or Shift_JIS (MS932).
' - Delimiter is auto-detected: comma / semicolon / tab.
' =========================================

Public Sub ImportCsv_AllText()
    Dim csvPath As String, enc As String
    Dim delim As String
    Dim lines As Collection
    Dim maxCols As Long
    Dim rowCount As Long

    csvPath = PickCsvFile()
    If Len(csvPath) = 0 Then Exit Sub

    enc = ChooseEncoding() ' "utf-8" or "shift_jis"
    If Len(enc) = 0 Then Exit Sub

    delim = AutoDetectDelimiter(csvPath, enc)
    If Len(delim) = 0 Then
        MsgBox "Failed to detect delimiter.", vbExclamation
        Exit Sub
    End If

    Set lines = ReadSomeLines(csvPath, enc, 100000000)
    If lines Is Nothing Or lines.Count = 0 Then
        MsgBox "No content.", vbExclamation
        Exit Sub
    End If

    maxCols = DetectMaxColumnsFromLines(lines, delim)
    If maxCols <= 0 Then
        MsgBox "Failed to detect column count.", vbExclamation
        Exit Sub
    End If

    rowCount = lines.Count
    RenderCsvToSheet lines, delim, maxCols, rowCount, GetNullToken()

    MsgBox "Done: imported " & maxCols & " columns as TEXT (unquoted empty -> " & GetNullToken() & ", quoted """" -> empty, others kept as string). Rows where ALL fields are " & GetNullToken() & " were skipped.", vbInformation
End Sub

' ===== NULL token (Unicode) =====
Private Function GetNullToken() As String
    ' << NULL >> = U+00AB + space + NULL + space + U+00BB
    GetNullToken = ChrW(&H00AB) & " NULL " & ChrW(&H00BB)
End Function

' ===== File picker =====
Private Function PickCsvFile() As String
    With Application.FileDialog(msoFileDialogFilePicker)
        .Title = "Select CSV/TXT file"
        .Filters.Clear
        .Filters.Add "CSV/TXT", "*.csv;*.txt", 1
        .AllowMultiSelect = False
        If .Show <> -1 Then Exit Function
        PickCsvFile = .SelectedItems(1)
    End With
End Function

' ===== Encoding chooser =====
Private Function ChooseEncoding() As String
    Dim ans As VbMsgBoxResult
    ans = MsgBox( _
        "Choose encoding:" & vbCrLf & vbCrLf & _
        "Yes  = UTF-8" & vbCrLf & _
        "No   = Shift_JIS (MS932)" & vbCrLf & _
        "Cancel = Abort", _
        vbYesNoCancel + vbQuestion, "CSV Encoding")

    If ans = vbYes Then
        ChooseEncoding = "utf-8"
    ElseIf ans = vbNo Then
        ChooseEncoding = "shift_jis"
    Else
        ChooseEncoding = ""
    End If
End Function

' ===== Auto-detect delimiter (comma / semicolon / tab) =====
Private Function AutoDetectDelimiter(ByVal filePath As String, ByVal charset As String) As String
    Dim lines As Collection
    Set lines = ReadSomeLines(filePath, charset, 200)
    If lines Is Nothing Or lines.Count = 0 Then Exit Function

    Dim cand(1 To 3) As String
    Dim score(1 To 3) As Long
    Dim i As Long, j As Long
    Dim ln As String

    cand(1) = ","
    cand(2) = ";"
    cand(3) = vbTab

    For i = 1 To lines.Count
        ln = CStr(lines(i))
        For j = 1 To 3
            score(j) = score(j) + CsvFieldCount(ln, cand(j))
        Next j
    Next i

    Dim bestIdx As Long, bestVal As Long
    bestIdx = 0: bestVal = -1
    For j = 1 To 3
        If score(j) > bestVal Then
            bestVal = score(j)
            bestIdx = j
        End If
    Next j

    If bestIdx > 0 Then AutoDetectDelimiter = cand(bestIdx)
End Function

' ===== Detect MAX columns on given lines (quote-aware) =====
Private Function DetectMaxColumnsFromLines(ByVal lines As Collection, ByVal delim As String) As Long
    Dim i As Long, c As Long, mx As Long
    Dim ln As String

    For i = 1 To lines.Count
        ln = CStr(lines(i))
        c = CsvFieldCount(ln, delim)
        If c > mx Then mx = c
    Next i

    DetectMaxColumnsFromLines = mx
End Function

' ===== Read top N lines via ADODB.Stream (late binding, no reference needed) =====
Private Function ReadSomeLines(ByVal filePath As String, ByVal charset As String, ByVal maxLines As Long) As Collection
    On Error GoTo EH

    Dim stm As Object  ' ADODB.Stream
    Dim txt As String, arr As Variant
    Dim i As Long, cnt As Long

    Set stm = CreateObject("ADODB.Stream")
    stm.Type = 2 ' adTypeText
    stm.Charset = charset
    stm.Open
    stm.LoadFromFile filePath
    txt = stm.ReadText(-1)
    stm.Close
    Set stm = Nothing

    ' Normalize line breaks to LF
    txt = Replace(txt, vbCrLf, vbLf)
    txt = Replace(txt, vbCr, vbLf)

    arr = Split(txt, vbLf)

    Dim col As New Collection
    For i = LBound(arr) To UBound(arr)
        col.Add CStr(arr(i))
        cnt = cnt + 1
        If cnt >= maxLines Then Exit For
    Next i

    Set ReadSomeLines = col
    Exit Function

EH:
    Set ReadSomeLines = Nothing
End Function

' ===== Count fields in one line (quote-aware, handles escaped quotes "") =====
Private Function CsvFieldCount(ByVal lineText As String, ByVal delim As String) As Long
    Dim i As Long, n As Long, inQuote As Boolean
    Dim ch As String

    If Len(lineText) = 0 Then
        CsvFieldCount = 1 ' treat empty line as 1 empty field
        Exit Function
    End If

    n = 1
    For i = 1 To Len(lineText)
        ch = Mid$(lineText, i, 1)

        If ch = """" Then
            If inQuote Then
                If i < Len(lineText) And Mid$(lineText, i + 1, 1) = """" Then
                    i = i + 1 ' escaped quote ("")
                Else
                    inQuote = False
                End If
            Else
                inQuote = True
            End If

        ElseIf ch = delim And Not inQuote Then
            n = n + 1
        End If
    Next i

    CsvFieldCount = n
End Function

' ===== Parse one CSV line -> values() & wasQuoted() =====
' Returns number of fields; arrays are 1-based
Private Function ParseCsvLine(ByVal lineText As String, ByVal delim As String, _
                             ByRef values() As String, ByRef wasQuoted() As Boolean) As Long
    Dim i As Long, ch As String, inQuote As Boolean
    Dim sb As String
    Dim listVal As Collection, listQ As Collection
    Dim curQuoted As Boolean

    Set listVal = New Collection
    Set listQ = New Collection
    curQuoted = False

    i = 1
    Do While i <= Len(lineText)
        ch = Mid$(lineText, i, 1)

        If ch = """" Then
            If inQuote Then
                If i < Len(lineText) And Mid$(lineText, i + 1, 1) = """" Then
                    sb = sb & """" ' escaped quote
                    i = i + 1
                Else
                    inQuote = False
                End If
            Else
                inQuote = True
                curQuoted = True
            End If

        ElseIf ch = delim And Not inQuote Then
            listVal.Add sb
            listQ.Add curQuoted
            sb = ""
            curQuoted = False

        Else
            sb = sb & ch
        End If

        i = i + 1
    Loop

    listVal.Add sb
    listQ.Add curQuoted

    Dim n As Long, idx As Long
    n = listVal.Count
    ReDim values(1 To n)
    ReDim wasQuoted(1 To n)

    For idx = 1 To n
        values(idx) = CStr(listVal(idx))
        wasQuoted(idx) = CBool(listQ(idx))
    Next idx

    ParseCsvLine = n
End Function

' ===== Render to sheet with rules (set "@" before writing to preserve strings) =====
Private Sub RenderCsvToSheet(ByVal lines As Collection, ByVal delim As String, _
                             ByVal maxCols As Long, ByVal rowCount As Long, _
                             ByVal nullToken As String)
    Dim ws As Worksheet
    Set ws = ActiveSheet
    ws.Cells.Clear

    ' Pre-apply Text format to avoid Excel auto-conversion (e.g., "00", big ints)
    Dim target As Range
    Set target = ws.Range(ws.Cells(1, 1), ws.Cells(rowCount, IIf(maxCols > 1, maxCols, 1)))
    target.NumberFormat = "@"

    Dim r As Long, c As Long
    Dim vals() As String, qf() As Boolean
    Dim cnt As Long, outVal As String
    Dim i As Long
    Dim allNullRow As Boolean

    r = 1
    For i = 1 To lines.Count
        cnt = ParseCsvLine(CStr(lines(i)), delim, vals, qf)

        allNullRow = True

        ' First pass: check if the row is ALL nullToken after applying rules
        For c = 1 To maxCols
            outVal = ComputeOutVal(vals, qf, cnt, c, nullToken)
            If outVal <> nullToken Then
                allNullRow = False
                Exit For
            End If
        Next c

        If allNullRow Then
            GoTo ContinueNextLine
        End If

        ' Second pass: write values
        For c = 1 To maxCols
            outVal = ComputeOutVal(vals, qf, cnt, c, nullToken)
            ws.Cells(r, c).Value = outVal
        Next c

        r = r + 1

ContinueNextLine:
    Next i
End Sub

' Compute output value for one column based on rules
Private Function ComputeOutVal(ByRef vals() As String, ByRef qf() As Boolean, _
                               ByVal cnt As Long, ByVal colIdx As Long, _
                               ByVal nullToken As String) As String
    If colIdx <= cnt Then
        If Len(vals(colIdx)) = 0 Then
            If qf(colIdx) Then
                ComputeOutVal = ""          ' quoted empty -> keep empty
            Else
                ComputeOutVal = nullToken   ' unquoted empty -> NULL token
            End If
        Else
            ComputeOutVal = vals(colIdx)    ' keep as-is
        End If
    Else
        ComputeOutVal = nullToken           ' missing tail => NULL token
    End If
End Function
