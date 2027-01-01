#!/bin/bash
# Build ModTool.exe
cd "$(dirname "$0")"
MSYS_NO_PATHCONV=1 /c/Windows/Microsoft.NET/Framework64/v4.0.30319/csc.exe -nologo -target:winexe -platform:x64 -optimize -win32icon:app.ico -out:ModTool.exe -r:System.Windows.Forms.dll -r:System.Drawing.dll -r:System.Web.Extensions.dll -r:System.IO.Compression.dll -r:System.IO.Compression.FileSystem.dll 'src\ModTool.cs'
