# LimboPack

![Java](https://img.shields.io/badge/Java-21+-ED8B00?style=flat-square&logo=java)
![Velocity](https://img.shields.io/badge/Velocity-3.x--4.0.0+-9B59B6?style=flat-square)
![LimboAPI](https://img.shields.io/badge/LimboAPI-26.2-3498DB?style=flat-square)
![Gradle](https://img.shields.io/badge/Gradle-9.4.0-02303A?style=flat-square&logo=gradle)
![SQLite](https://img.shields.io/badge/SQLite-3-003B57?style=flat-square&logo=sqlite)
![MySQL](https://img.shields.io/badge/MySQL-8+-4479A1?style=flat-square&logo=mysql)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-12+-336791?style=flat-square&logo=postgresql)

**LimboPack — это гибкая, модульная система авторизации для прокси-серверов Velocity. Каждая команда и модуль функционируют с асинхронной обработкой запросов (BCrypt + HikariCP), не нагружая основной поток сервера.**

---

## 📜 Команды и права (Permissions)

| Команда | Описание | Право (Permission Node) |
|:---|:---|:---|
| `/register <пароль> [повтор]` | Регистрация нового аккаунта *(повтор требуется при `register-need-repeat: true`)* | — *(алиасы в `modules/auth.yml`)* |
| `/login <пароль>` | Авторизация зарегистрированного игрока | — *(алиасы в `modules/auth.yml`)* |
| `/changepassword <old> <new>` | Смена пароля игроком *(старый пароль требуется при `change-password-need-old: true`; без него — `/changepassword <новый>`)* | `limbopack.commands.changepassword` |
| `/unregister <пароль> confirm` | Удаление своего аккаунта *(требуется подтверждение `confirm`)* | `limbopack.commands.unregister` |
| `/destroysession` | Завершение текущей активной сессии (выход из системы) | `limbopack.commands.destroysession` |
| `/limbopack` | Главная команда плагина и справка по командам | `limbopack.commands.help` |
| `/limbopack reload` | Перезагрузка конфигурации плагина и модулей | `limbopack.admin.reload` |
| `/limbopack info` | Просмотр статистики (всего аккаунтов, онлайн, в лимбо, авторизовано) | `limbopack.admin.info` |
| `/limbopack who <ник>` | Детальная проверка статуса игрока (UUID, IP, рег. дата, вход, онлайн) | `limbopack.admin.who` |
| `/forcelogin <ник>` | Принудительная авторизация игрока, находящегося в лимбо | `limbopack.admin.forcelogin` |
| `/forceregister <ник> <пароль>` | Принудительная регистрация аккаунта администратором | `limbopack.admin.forceregister` |
| `/forcechangepassword <ник> <новый>` | Принудительная смена пароля игрока | `limbopack.admin.forcechangepassword` |
| `/forceunregister <ник>` | Принудительное удаление аккаунта игрока | `limbopack.admin.forceunregister` |
| — | Полный обход авторизации в Limbo (игрок автоматически пропускается без входа в виртуальный мир) | `limbopack.auth.bypass` |
| — | Полный доступ ко всем административным командам плагина | `limbopack.admin.*` |
