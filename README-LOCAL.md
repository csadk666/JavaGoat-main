# Windows 本地运行

双击 start-local.cmd，等待启动完成后会自动打开 http://127.0.0.1:18080/login。
登录账号 admin，密码 admin，验证码填写页面图片中的字符。
其他账号：agent / agent、test / test。

双击 stop-local.cmd 停止项目及本项目专用的 MySQL 实例。再次启动保留已有数据。
修改源码后，在本目录 PowerShell 执行：.\start-local.ps1 -Rebuild
重建前请先运行 stop-local.cmd。

本机已配置：
- JDK 8：C:\Users\ccc\.jdks\corretto-1.8.0_502
- Maven 3.9.16：路径记录在 .local/tools.json
- MySQL 8.0.44：复用已安装程序，项目独立实例监听 127.0.0.1:13306
- Web：127.0.0.1:18080，Spring profile 为 local
- 数据库名：JavaSecLab，应用用户 javagoat
- 数据和数据库密码保存在 .local 中，已加入 .gitignore
- 上传和静态文件位于 .local/upload、.local/static

日志：
- 构建：.local/build.log
- 应用：.local/app.stdout.log、.local/app.stderr.log、logs/
- 数据库：.local/mysql.log

保留 .local/mysql-data 可保留所有练习数据；勿删除后直接启动。
启动脚本使用本机工具路径；移动项目或换电脑时请重新配置 .local 下的路径和数据库。
