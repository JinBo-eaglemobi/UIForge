; *** Inno Setup version 6.2.0+ Chinese (Simplified) messages ***
;
; To download user-contributed translations of this file, go to:
;   https://jrsoftware.org/files/istrans/
;
; Note: When translating this file, do not remove the %1, %2, etc.
; placeholders, they will be replaced with actual values at runtime.

[LangOptions]
LanguageName=简体中文
LanguageID=$0804
LanguageCodePage=936
DialogFontName=Microsoft YaHei UI
DialogFontSize=9
WelcomeFontName=Microsoft YaHei UI
WelcomeFontSize=12
TitleFontName=Microsoft YaHei UI
TitleFontSize=29
CopyrightFontName=Microsoft YaHei UI
CopyrightFontSize=9

[Messages]

; *** Application titles
SetupAppTitle=安装
SetupWindowTitle=安装 - %1
UninstallAppTitle=卸载
UninstallWindowTitle=卸载 - %1

; *** Misc. common external strings
ExitSetupTitle=退出安装
ExitSetupMessage=安装程序尚未完成安装。如果您现在退出，程序将不会被安装。%n%n您可以稍后重新运行安装程序以完成安装。%n%n确定要退出安装程序吗？
AboutSetupMenuItem=关于安装程序(&A)...
AboutSetupTitle=关于安装程序
AboutSetupMessage=%1 版本 %2%n%3%n%n%1 主页:%n%4
AboutSetupNote=
TranslatorNote=

; *** Buttons
ButtonBack=< 上一步(&B)
ButtonNext=下一步(&N) >
ButtonInstall=安装(&I)
ButtonOK=确定
ButtonCancel=取消
ButtonYes=是(&Y)
ButtonYesToAll=全部选是(&A)
ButtonNo=否(&N)
ButtonNoToAll=全部选否(&O)
ButtonFinish=完成(&F)
ButtonBrowse=浏览(&B)...
ButtonWizardBrowse=浏览(&R)...
ButtonNewFolder=新建文件夹(&M)

; *** "Select Language" dialog strings
SelectLanguageTitle=选择安装语言
SelectLanguageLabel=选择安装过程中使用的语言:

; *** Common wizard text
ClickNext=单击“下一步”继续，或单击“取消”退出安装程序。
BeveledLabel=
BrowseDialogTitle=浏览文件夹
BrowseDialogLabel=从列表中选择一个文件夹，然后单击“确定”。
NewFolderName=新建文件夹

; *** "Welcome" wizard page
WelcomeLabel1=欢迎使用 [name] 安装向导
WelcomeLabel2=现在将把 [name/ver] 安装到您的电脑中。%n%n建议您在继续之前关闭所有其它应用程序。

; *** "Password" wizard page
WizardPassword=密码
PasswordLabel1=此安装受密码保护。
PasswordLabel3=请输入密码，然后单击“下一步”继续。密码区分大小写。
PasswordEditLabel=密码(&P):
IncorrectPassword=您输入的密码不正确。请重试。

; *** "License Agreement" wizard page
WizardLicense=许可协议
LicenseLabel=在继续安装之前，请阅读以下重要信息。
LicenseLabel3=请阅读以下许可协议。在继续安装之前，您必须接受此协议的条款。
LicenseAccepted=我同意此协议(&A)
LicenseNotAccepted=我拒绝此协议(&D)

; *** "Information" wizard pages
WizardInfoBefore=信息
InfoBeforeLabel=在继续安装之前，请阅读以下重要信息。
InfoBeforeClickLabel=准备好继续安装后，请单击“下一步”。
WizardInfoAfter=信息
InfoAfterLabel=在继续安装之前，请阅读以下重要信息。
InfoAfterClickLabel=准备好继续安装后，请单击“下一步”。

; *** "User Info" wizard page
WizardUserInfo=用户信息
UserInfoDesc=请输入您的信息。
UserInfoName=用户名(&U):
UserInfoOrg=组织(&O):
UserInfoSerial=序列号(&S):
UserInfoNameRequired=您必须输入用户名。

; *** "Select Destination Location" wizard page
WizardSelectDir=选择目标位置
SelectDirDesc=程序将安装到哪个文件夹？
SelectDirLabel3=安装程序将把 [name] 安装到以下文件夹中。
SelectDirBrowseLabel=单击“下一步”继续。如果您想选择其它文件夹，请单击“浏览”。
DiskSpaceMBLabel=至少需要 [mb] MB 的可用磁盘空间。
CannotInstallToUNC=安装程序无法安装到网络共享路径。
InvalidPath=您必须输入一个包含驱动器盘符的完整路径；例如:%n%nC:\APP%n%n或者以下形式的 UNC 路径:%n%n\\server\share
InvalidDrive=您选择的驱动器或网络共享不存在或无法访问。请选择其它位置。
DiskSpaceWarningTitle=磁盘空间不足
DiskSpaceWarning=安装程序至少需要 %1 KB 的可用磁盘空间，但所选驱动器只有 %2 KB 可用。%n%n您仍然要继续吗？
DirNameTooLong=文件夹名称或路径太长。
InvalidDirName=文件夹名称无效。
BadDirName386=文件夹名称不能包含以下字符:%n%n%1
DirExistsTitle=文件夹已存在
DirExists=文件夹:%n%n%1%n%n已经存在。您仍然要安装到此文件夹吗？
DirDoesntExistTitle=文件夹不存在
DirDoesntExist=文件夹:%n%n%1%n%n不存在。您想要创建此文件夹吗？

; *** "Select Components" wizard page
WizardSelectComponents=选择组件
SelectComponentsDesc=应该安装哪些组件？
SelectComponentsLabel2=选择您要安装的组件；清除您不想安装的组件。准备好后，单击“下一步”。
FullInstallation=完全安装
CompactInstallation=精简安装
CustomInstallation=自定义安装
NoUninstallWarningTitle=组件已存在
NoUninstallWarning=安装程序检测到以下组件已安装在您的计算机上:%n%n%1%n%n取消选择这些组件将不会卸载它们。%n%n您仍要继续吗？
ComponentSize1=%1 KB
ComponentSize2=%1 MB
ComponentsDiskSpaceMBLabel=当前选择至少需要 [mb] MB 的磁盘空间。

; *** "Select Additional Tasks" wizard page
WizardSelectTasks=选择附加任务
SelectTasksDesc=应该执行哪些附加任务？
SelectTasksLabel2=选择您想要安装程序在安装 [name] 时执行的附加任务，然后单击“下一步”。

; *** "Select Start Menu Folder" wizard page
WizardSelectProgramGroup=选择开始菜单文件夹
SelectStartMenuFolderDesc=程序快捷方式放置在何处？
SelectStartMenuFolderLabel3=安装程序将在以下开始菜单文件夹中创建程序的快捷方式。
SelectStartMenuFolderBrowseLabel=单击“下一步”继续。如果您想选择其它文件夹，请单击“浏览”。
MustEnterGroupName=您必须输入文件夹名称。
GroupNameTooLong=文件夹名称或路径太长。
InvalidGroupName=文件夹名称无效。
BadGroupName=文件夹名称不能包含以下任何字符:%n%n%1
NoProgramGroupCheck2=不创建开始菜单文件夹(&D)

; *** "Ready to Install" wizard page
WizardReady=准备安装
ReadyLabel1=安装程序现在已准备好开始将 [name] 安装到您的计算机中。
ReadyLabel2a=单击“安装”继续安装，或单击“上一步”检查或更改任何设置。
ReadyLabel2b=单击“安装”继续安装。
ReadyMemoUserInfo=用户信息:
ReadyMemoDir=目标位置:
ReadyMemoType=安装类型:
ReadyMemoComponents=选定组件:
ReadyMemoGroup=开始菜单文件夹:
ReadyMemoTasks=附加任务:

; *** TDownloadWizardPage wizard page and Windows Mist display strings
DownloadingLabel=正在下载附加文件...
ButtonStopDownload=停止下载(&S)
StopDownload=您确定要停止下载吗？
ErrorDownloadAborted=下载已中止
ErrorDownloadFailed=下载失败: %1 %2
ErrorDownloadSizeFailed=获取大小失败: %1 %2
ErrorFileHash1=文件校验失败: %1
ErrorFileHash2=无效校验码: 期望 %1，实际 %2
ErrorProgress=无效进度: %1 之于 %2
ErrorFileSize=无效文件大小: 期望 %1，实际 %2

; *** "Preparing to Install" wizard page
WizardPreparing=正在准备安装
PreparingDesc=安装程序正在准备将 [name] 安装到您的计算机中。
PreviousInstallNotCompleted=先前程序的安装/卸载未完成。您需要重新启动计算机才能完成该安装。%n%n重新启动计算机后，请再次运行安装程序以完成 [name] 的安装。
CannotContinue=安装程序无法继续。请单击“取消”退出。
ApplicationsFound=以下应用程序正在使用需要由安装程序更新的文件。建议您允许安装程序自动关闭这些应用程序。
ApplicationsFound2=以下应用程序正在使用需要由安装程序更新的文件。建议您允许安装程序自动关闭这些应用程序。安装完成后，安装程序将尝试重新启动这些应用程序。
CloseApplications=自动关闭应用程序(&A)
DontCloseApplications=不要关闭应用程序(&D)
ErrorCloseApplications=安装程序无法自动关闭所有应用程序。建议您在继续之前关闭所有使用需要由安装程序更新的文件的应用程序。
PrepareToInstallNeedsRestart=安装程序必须重新启动计算机。在重新启动计算机后，请再次运行安装程序以完成 [name] 的安装。%n%n您现在想要重新启动计算机吗？

; *** "Installing" wizard page
WizardInstalling=正在安装
InstallingLabel=安装程序正在将 [name] 安装到您的计算机中，请稍候。

; *** "Setup Completed" wizard page
FinishedHeadingLabel=[name] 安装向导完成
FinishedLabelNoIcons=安装程序已在您的计算机中安装了 [name]。
FinishedLabel=安装程序已在您的计算机中安装了 [name]。可以通过选择已安装的图标来运行该应用程序。
ClickFinish=单击“完成”退出安装程序。
FinishedRestartLabel=为了完成 [name] 的安装，安装程序必须重新启动您的计算机。您想现在重新启动吗？
FinishedRestartMessage=为了完成 [name] 的安装，安装程序必须重新启动您的计算机。%n%n您想现在重新启动吗？
ShowReadmeCheck=是，我想阅读自述文件
YesRadio=是，现在重新启动计算机(&Y)
NoRadio=否，我稍后重新启动计算机(&N)

; *** "Setup Needs the Next Disk" popup texts
ChangeDiskTitle=安装程序需要下一张磁盘
SelectDiskLabel2=请插入磁盘 %1 并单击“确定”。%n%n如果此磁盘中的文件可以在不同于下面显示的文件夹中找到，请输入正确的路径或单击“浏览”。
PathLabel=路径(&P):
FileNotInDir2=文件“%1”在“%2”中找不到。请插入正确的磁盘或选择其它文件夹。

; *** Installation phase messages
FileContainsErrors=文件“%1”包含错误，无法读取。
FileError=尝试复制文件时出错:%n%n%1%n%n%2%n%n单击“重试”重试，“忽略”跳过此文件(不推荐)，或“中止”取消安装。
FileError_NoIgnore=尝试复制文件时出错:%n%n%1%n%n%2%n%n单击“重试”重试，或“取消”取消安装。
SourceDoesntExist=源文件“%1”不存在。
ExistingFileReadOnly2=无法替换现有的文件，因为它是只读的。
ExistingFileReadOnlyRetry=单击“重试”删除只读属性并重试，单击“忽略”跳过此文件，或单击“中止”取消安装。
ExistingFileReadOnlyKeepExisting=单击“重试”删除只读属性并重试，单击“保留”保留现有文件，或单击“中止”取消安装。
ErrorReadingExistingVersion=尝试读取现有文件版本信息时出错:
ChecksumFail=校验和失败:
DeleteRetry=单击“重试”重试，或单击“取消”取消。
DeleteFileFailed=删除文件失败。
RegistrationExecutable=注册可执行文件
UnregistrationExecutable=取消注册可执行文件
RegisterServer=注册 DLL/OCX: %1
UnregisterServer=取消注册 DLL/OCX: %1
RegisterTypeLib=注册类型库: %1
UnregisterTypeLib=取消注册类型库: %1
IniFileError=在创建或修改 INI 文件时发生错误。
FileAbortRetryIgnore=单击“重试”重试，单击“忽略”继续，或单击“中止”取消安装。
FileAbortRetryIgnore2=单击“重试”重试，单击“忽略”跳过此文件(不推荐)，或单击“中止”取消安装。

; *** Post-installation errors
ErrorOpeningReadme=尝试打开自述文件时发生错误。
ErrorRestartingComputer=安装程序无法重新启动计算机。请手动重新启动。

; *** Uninstaller messages
UninstallNotFound=文件“%1”不存在。无法卸载。
UninstallOpenError=文件“%1”无法打开。无法卸载。
UninstallUnsupportedVer=此版本的卸载程序无法识别卸载日志文件“%1”的格式。无法卸载。
UninstallUnknownEntry=在卸载日志中遇到未知条目 (%1)。
ConfirmUninstall=您确定要完全删除 %1 及其所有组件吗？
UninstallOnlyOnWin64=此安装程序只能在 64 位 Windows 上卸载。
OnlyAdminCanUninstall=此安装程序只能由具有管理员权限的用户卸载。
UninstallStatusLabel=正在从您的计算机中删除 %1，请稍候。
UninstalledAll=%1 已成功从您的计算机中删除。
UninstalledMost=%1 卸载完成。%n%n部分元素无法删除。这些元素可以手动删除。
UninstalledAndNeedsRestart=为了完成 %1 的卸载，必须重新启动您的计算机。%n%n您想现在重新启动吗？
UninstallDataQuestion=您是否还想删除所有用户数据？

; *** Uninstallation phase messages
ConfirmDeleteSharedFileTitle=删除共享文件？
ConfirmDeleteSharedFile2=系统指示以下共享文件不再被任何程序使用。您想要卸载程序删除此共享文件吗？%n%n如果任何程序仍然使用此文件并且它被删除，这些程序可能无法正常运行。如果您不确定，请选择“否”。让文件保留在系统中不会造成任何损害。
SharedFileNameLabel=文件名:
SharedFileIsInUse=共享文件“%1”当前正在使用中。
SharedFileNotInUse=共享文件“%1”当前没有被使用。
DeletingFile=正在删除文件: %1
DeletingRegistryKey=正在删除注册表项: %1
DeletingRegistryValue=正在删除注册表值: %1
DeletingINIEntry=正在删除 INI 条目: %1
DeletingUninstallEntry=正在删除卸载条目: %1
DeletingIniFile=正在删除 INI 文件: %1
DeletingDir=正在删除目录: %1
UnregisteringDLL=正在取消注册 DLL: %1
UnregisteringTypeLib=正在取消注册类型库: %1

; *** Progress gauge status messages
StatusClosingApplications=正在关闭应用程序...
StatusCreateDirs=正在创建目录...
StatusExtractFiles=正在解压缩文件...
StatusCreateIcons=正在创建快捷方式...
StatusCreateIniEntries=正在创建 INI 条目...
StatusCreateRegistryEntries=正在创建注册表项...
StatusRegisterFiles=正在注册文件...
StatusSavingUninstall=正在保存卸载信息...
StatusRunProgram=正在完成安装...
StatusRestartingApplications=正在重新启动应用程序...
StatusRestarting=正在重新启动计算机...
StatusUninstalling=正在卸载 %1...

; *** Custom messages used by Setup
[CustomMessages]
CreateDesktopIcon=创建桌面快捷方式(&D)
AdditionalIcons=附加图标:
LaunchProgram=启动 %1
