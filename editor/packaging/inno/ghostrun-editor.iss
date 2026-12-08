; GhostRun 路线编辑器 · Windows 安装器（Inno Setup 6.6+，深色 miuix 向导）
;
; 设计要点：
;   - 整窗深色（WizardStyle=modern dark），左侧品牌大图 + 右上角应用图标
;   - 每用户安装，不需要管理员：装到 %LOCALAPPDATA%\GhostRun Editor
;   - 用户路线库在 %LOCALAPPDATA%\GhostRun\data，升级/卸载都不动
;   - 自带卸载器（应用和功能里可见），开始菜单 + 可选桌面快捷方式
;
; 构建：
;   python editor/packaging/inno/make-inno-art.py
;   "%LOCALAPPDATA%\Programs\Inno Setup 6\ISCC.exe" /DMySourceDir=<app-image> /DMyAppVersion=1.0.4 /O<输出目录> editor/packaging/inno/ghostrun-editor.iss

#ifndef MyAppVersion
  #define MyAppVersion "1.0.4"
#endif
#ifndef MySourceDir
  #define MySourceDir "..\..\build\jpackage\GhostRunEditor"
#endif

#define MyAppName "GhostRun 路线编辑器"
#define MyAppShortName "GhostRun"
#define MyAppPublisher "GhostRun"
#define MyAppExeName "GhostRunEditor.exe"
#define MyAppId "{{3E9C1A54-7B2D-4F68-9C41-5A0D8E6B2F73}"

[Setup]
AppId={#MyAppId}
AppName={#MyAppName}
AppVersion={#MyAppVersion}
AppVerName={#MyAppName} {#MyAppVersion}
AppPublisher={#MyAppPublisher}
VersionInfoVersion={#MyAppVersion}
DefaultDirName={localappdata}\GhostRun Editor
DefaultGroupName={#MyAppShortName}
DisableProgramGroupPage=yes
DisableWelcomePage=no
DisableDirPage=no
PrivilegesRequired=lowest
OutputBaseFilename=GhostRunEditor-{#MyAppVersion}-setup
SetupIconFile=..\app-icon.ico
UninstallDisplayIcon={app}\{#MyAppExeName}
UninstallDisplayName={#MyAppName}
Compression=lzma2/ultra64
SolidCompression=yes
WizardStyle=modern dark includetitlebar
WizardSizePercent=100
WizardImageFile=ghostrun-wizard.bmp,ghostrun-wizard-150.bmp
WizardSmallImageFile=ghostrun-wizard-small.bmp,ghostrun-wizard-small-150.bmp
WizardImageStretch=no
WizardBackColor=#1E1E1E
WizardResizable=no
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
CloseApplications=yes
RestartApplications=no

[Languages]
Name: "chinesesimplified"; MessagesFile: "ChineseSimplified.isl"

[Tasks]
Name: "desktopicon"; Description: "创建桌面快捷方式"; GroupDescription: "附加任务："; Flags: checkedonce

[Files]
; 程序本体（app-image）。路线库不放进安装目录，避免覆盖用户数据。
Source: "{#MySourceDir}\*"; DestDir: "{app}"; Excludes: "app\editor\data\tracks\*"; Flags: ignoreversion recursesubdirs createallsubdirs
; 首次安装放一份示例路线到用户数据目录；已有文件不覆盖，卸载也不删。
Source: "{#MySourceDir}\app\editor\data\tracks\*.json"; DestDir: "{localappdata}\GhostRun\data\tracks"; Flags: onlyifdoesntexist uninsneveruninstall

[Icons]
Name: "{group}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"
Name: "{group}\卸载 {#MyAppName}"; Filename: "{app}\unins000.exe"
Name: "{autodesktop}\{#MyAppShortName}"; Filename: "{app}\{#MyAppExeName}"; Tasks: desktopicon

[Run]
Filename: "{app}\{#MyAppExeName}"; Description: "运行 {#MyAppName}"; Flags: nowait postinstall skipifsilent

[UninstallDelete]
; 用户路线库保留，卸载不删数据。
Type: filesandordirs; Name: "{app}\app\editor\data"

[Messages]
; 深色向导里也把完成页说明改成数据位置
FinishedHeadingLabel=安装完成
FinishedLabel=GhostRun 路线编辑器已安装完成。%n%n路线库与安装目录分离，升级和卸载都不会删除你的路线。
