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
;   "%LOCALAPPDATA%\Programs\Inno Setup 6\ISCC.exe" /DMySourceDir=<app-image> /DMyAppVersion=<版本号> /O<输出目录> editor/packaging/inno/ghostrun-editor.iss
;   版本号必须由构建方传入：写死的默认值会让安装包显示一个与实际不符的版本。

#ifndef MyAppVersion
  ; 兜底值：正常构建一定会用 /DMyAppVersion 覆盖它。
  #define MyAppVersion "0.0.0"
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
; x64compatible 覆盖 x64 与 ARM64（Inno Setup 6.3+），与 jpackage 的 windows-x64 / windows-arm64 产物一致。
; 不要收窄成 x64：ARM64 包也要能装。
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
CloseApplications=yes
RestartApplications=no
; 应用启动时创建同名互斥量（见 launcher/AppMutex.kt）。
; 没有它时：窗口收进托盘后 Restart Manager 枚举不到顶层窗口，
; 安装器检测不到实例，覆盖安装会撞上被 JVM 占用的 exe / jar。
AppMutex=GhostRunEditorSingleInstance

[Languages]
Name: "chinesesimplified"; MessagesFile: "ChineseSimplified.isl"

[Tasks]
Name: "desktopicon"; Description: "创建桌面快捷方式"; GroupDescription: "附加任务："; Flags: checkedonce

[Files]
; 程序本体（app-image）。路线库和本地配置不放进安装目录，避免覆盖用户数据或带入开发配置。
Source: "{#MySourceDir}\*"; DestDir: "{app}"; Excludes: "app\editor\data\tracks\*;app\local.properties"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\{#MyAppName}"; Filename: "{app}\{#MyAppExeName}"
Name: "{group}\卸载 {#MyAppName}"; Filename: "{app}\unins000.exe"
Name: "{autodesktop}\{#MyAppShortName}"; Filename: "{app}\{#MyAppExeName}"; Tasks: desktopicon

[Run]
Filename: "{app}\{#MyAppExeName}"; Description: "运行 {#MyAppName}"; Flags: nowait postinstall skipifsilent

[Registry]
; 启动器用 HKCU\...\Run\GhostRunEditor 实现开机自启（见 launcher/LauncherSettings.kt）。
; 卸载时必须清掉，否则每次登录 Windows 都会去启动一个已被删除的 exe 并弹「找不到文件」。
;
; 标志必须用 uninsdeletevalue（只删 GhostRunEditor 这一个值）。
; 绝不能用 uninsdeletekey：它的语义是「卸载时删除整个键，包含其下所有值与子键」，
; 而 Run 是 Windows 自身在用的键——用它会把用户当前账户下微信 / OneDrive / Steam /
; 代理工具等全部开机自启项一次性清空。Inno Setup 的防灾保护只拦「Subkey 为空或只有反斜杠」，
; 拦不住这种指向系统键的情况。
;
; ValueType: none = 安装时不动它（保留用户在设置页里的自启选择），只在卸载时删除。
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueName: "GhostRunEditor"; ValueType: none; Flags: uninsdeletevalue

[UninstallDelete]
; 用户路线库保留，卸载不删数据。
; 注意：安装版的用户数据固定在 %LOCALAPPDATA%\GhostRun\data（EditorData.kt），
; 不会再落进安装目录，所以这里删掉随包的示例路线目录是安全的。
Type: filesandordirs; Name: "{app}\app\editor\data"

[Messages]
; 深色向导里也把完成页说明改成数据位置
FinishedHeadingLabel=安装完成
FinishedLabel=GhostRun 路线编辑器已安装完成。%n%n路线库与安装目录分离，升级和卸载都不会删除你的路线。
