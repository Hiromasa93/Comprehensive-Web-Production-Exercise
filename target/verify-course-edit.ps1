Add-Type -AssemblyName System.Net.Http
$handler = [System.Net.Http.HttpClientHandler]::new()
$handler.AllowAutoRedirect = $false
$client = [System.Net.Http.HttpClient]::new($handler)
$client.DefaultRequestHeaders.Add('Accept', 'text/html')
$client.Timeout = [TimeSpan]::FromSeconds(20)
function Get-Page([string] $path, [int] $expected = 200) {
    $r = $client.GetAsync('http://localhost:8080' + $path).GetAwaiter().GetResult()
    if ([int]$r.StatusCode -ne $expected) { throw ('Unexpected GET: ' + $path + ' ' + [int]$r.StatusCode) }
    return $r.Content.ReadAsStringAsync().GetAwaiter().GetResult()
}
function Get-FormValues([string] $html) {
    $fields = @{}
    $fields.title = [System.Net.WebUtility]::HtmlDecode([regex]::Match($html, '(?s)<input[^>]*name="title"[^>]*value="([^"]*)"').Groups[1].Value)
    foreach ($field in @('summary','toolsAndMaterials','cuttingInstructions')) {
        $fields[$field] = [System.Net.WebUtility]::HtmlDecode([regex]::Match($html, '(?s)<textarea[^>]*name="' + $field + '"[^>]*>(.*?)</textarea>').Groups[1].Value)
    }
    return $fields
}
function Send-Update([int] $id, [hashtable] $fields, [bool] $hiddenMethod = $true) {
    $pairs = [System.Collections.Generic.Dictionary[string,string]]::new()
    foreach ($key in $fields.Keys) { $pairs.Add($key, $fields[$key]) }
    if ($hiddenMethod) { $pairs.Add('_method', 'PATCH') }
    $request = [System.Net.Http.HttpRequestMessage]::new([System.Net.Http.HttpMethod]::new($(if ($hiddenMethod) {'POST'} else {'PATCH'})), 'http://localhost:8080/admin/courses/' + $id)
    $request.Content = [System.Net.Http.FormUrlEncodedContent]::new($pairs)
    return $client.SendAsync($request).GetAwaiter().GetResult()
}
$list = Get-Page '/admin/courses'
if (-not $list.Contains('href="/admin/courses/6/edit"')) { throw 'Admin edit link missing' }
$original = Get-FormValues (Get-Page '/admin/courses/6/edit')
if ($original.title -notlike '動作確認用下書き_*') { throw 'Refusing to update non-test course' }
$publicBefore = Get-Page '/courses'
$publicDetailBefore = Get-Page '/courses/3'
$values = @{
    title = $original.title + '（編集確認）'
    summary = '概要の更新 <確認>'
    toolsAndMaterials = "道具A`n材料B"
    cuttingInstructions = '裁断工程の更新 & 確認'
    publicationStatus = 'PUBLIC'
    id = '3'
}
$r = Send-Update 6 $values
if ([int]$r.StatusCode -ne 302 -or $r.Headers.Location.OriginalString -ne '/admin/courses/6/edit') { throw ('Hidden PATCH failed: ' + [int]$r.StatusCode + ' ' + $r.Content.ReadAsStringAsync().GetAwaiter().GetResult()) }
$edit = Get-Page '/admin/courses/6/edit'
$saved = Get-FormValues $edit
foreach ($field in @('title','summary','toolsAndMaterials','cuttingInstructions')) {
    if ($saved[$field].Replace("`r`n","`n") -ne $values[$field].Replace("`r`n","`n")) { throw ('Round-trip failed: ' + $field) }
}
if (-not $edit.Contains('非公開') -or -not $edit.Contains('&lt;確認&gt;')) { throw 'Status or escaping incorrect' }
Write-Output 'PASS admin link, hidden PATCH, four-field update, redirect, escaped round-trip, URL id and status tampering ignored'
$r = Send-Update 6 @{title=$original.title} $false
if ([int]$r.StatusCode -ne 302) { throw 'PRIVATE title-only PATCH failed' }
$afterTitleOnly = Get-FormValues (Get-Page '/admin/courses/6/edit')
if ($afterTitleOnly.title -ne $original.title -or $afterTitleOnly.summary -ne '' -or $afterTitleOnly.toolsAndMaterials -ne '' -or $afterTitleOnly.cuttingInstructions -ne '') { throw 'PRIVATE title-only data incorrect' }
Write-Output 'PASS direct PATCH and PRIVATE title-only update'
foreach ($blank in @('', ' ', [string][char]0x3000, " `t`r`n$([char]0x3000) ")) {
    $r = Send-Update 6 @{title=$blank;summary='<script>retained</script>';toolsAndMaterials='入力保持：道具';cuttingInstructions='入力保持：裁断'}
    $html = $r.Content.ReadAsStringAsync().GetAwaiter().GetResult()
    if ([int]$r.StatusCode -ne 200 -or -not $html.Contains('講座名を入力してください。') -or -not $html.Contains('&lt;script&gt;retained&lt;/script&gt;') -or -not $html.Contains('入力保持：裁断')) { throw 'PRIVATE rejection or retained input failed' }
    $unchanged = Get-FormValues (Get-Page '/admin/courses/6/edit')
    if ($unchanged.title -ne $original.title -or $unchanged.summary -ne '') { throw 'Invalid update wrote to database' }
}
Write-Output 'PASS blank title rejection, retained escaped values, no update on invalid input'
$html = Get-Page '/admin/courses/9999/edit' 404
$r = Send-Update 9999 @{title='missing'}
$missing = $r.Content.ReadAsStringAsync().GetAwaiter().GetResult()
if ([int]$r.StatusCode -ne 404 -or -not $html.Contains('href="/admin/courses"') -or -not $missing.Contains('講座が見つかりません')) { throw 'Missing course handling failed' }
Write-Output 'PASS GET and PATCH missing id: HTTP 404 with admin return link'
if ((Get-Page '/courses') -ne $publicBefore -or (Get-Page '/courses/3') -ne $publicDetailBefore) { throw 'Public pages changed' }
foreach ($path in @('/courses/4','/courses/5','/courses/6','/courses/9999')) { $null = Get-Page $path 404 }
$null = Get-Page '/admin/courses/new'
Write-Output 'PASS public pages preserved, PRIVATE details 404, existing new form HTTP 200'
$client.Dispose()
