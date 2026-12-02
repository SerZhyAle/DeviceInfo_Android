# Google Play listing sources

The text of the store listing of DeviceInfo, phone and watch in one listing (application id `com.sza.deviceinfo`), in the
three authored languages. This file is the single source: the Play Console fields are filled from it, never the other way
round. Limits: title 30, short description 80, full description 4000, release notes 500 characters.

## Console fields

| Field | Value |
| --- | --- |
| App name | DeviceInfo |
| Default language | English (United States) `en-US`; translations Russian `ru-RU` and Ukrainian `uk` |
| Category | Tools |
| Contact e-mail | sza@ukr.net |
| Website | https://serzhyale.github.io/DeviceInfo_Android/ (the product landing; the source is linked from it) |
| Privacy policy | https://serzhyale.github.io/DeviceInfo_Android/privacy.html |
| Form factors | Phone and Wear OS (the watch package is uploaded to the same app) |
| Icon | `docs/play/icon-512.png` |
| Feature graphic | `docs/play/feature-graphic-1024x500.png` |

Both graphics are render targets of `tools/store/render-store-assets.ps1`; never edit them by hand. Repeatable
Play listing screenshots across `en-US`, `ru-RU` and `uk` come from emulator runs of
`tools/store/capture-play-screenshots.ps1` on the phone `store` build and the Wear OS build from controlled demo state
(checked by `tools/store/check-play-screenshots.ps1`); store upload stays an owner-authorized release step.

## English (en-US)

**Title:** DeviceInfo

**Short description:** Full information about your phone and your Wear OS watch.

**Full description:**

DeviceInfo shows everything Android tells an app about the device it runs on - on your phone and on your Wear OS watch.

On the phone
- Grouped, collapsible sections: App, Battery, Cameras, Device, Display, Hardware, Locale, Media and audio, Memory, Network, OS, Sensors, Storage, System, Time and User. The groups stay the way you leave them.
- Battery: charge speed in mA and watts, power profile, nominal profile, estimated time to a full charge and estimated runtime left.
- Copy, save or share the whole report, or copy one section. Values that identify the device in a network - the signature hash, local addresses and mount paths - are hidden in the default copy.
- Interface size: 100, 115, 130 or 150 percent for text, pictures and touch targets together, separate from the Android text size.
- Color theme: follow the system light or dark indigo look, lock light or dark, or choose one of six tinted themes including Dark Green.

On the watch
- Glanceable sections: Device, App, Memory, Storage, Phone connection, Health, Sensors, Wi-Fi and Environment. The watch remembers which groups you leave open.
- Interface size: one button steps the whole screen through 100, 115, 130 and 150 percent.
- Color theme: the indigo default or one of eight dark and light palettes.
- The time and the battery level at the top of the screen; scroll with the crown or the bezel.
- Send to phone hands the watch report to the paired phone, which stores it and shows a notification that opens or shares it.

Private by construction
- No account, no server, no telemetry, no ads. Neither app has the internet permission; what you see stays on the device unless you copy, save, share or send it yourself.
- Open source under the MIT License.

The apps speak 13 languages: English, Arabic, Bengali, Chinese (Simplified), French, German, Hindi, Italian, Portuguese, Russian, Spanish, Ukrainian and Urdu.

**Release notes (current release):**
- 13 languages on the phone and the watch
- Color themes on both
- New phone layout: report groups in an even grid
- Watch: time and battery on top, crown or bezel scrolling, better fit on round screens
- About screen on both
- New icon and a branded launch screen

## Russian (ru-RU)

**Название:** DeviceInfo

**Краткое описание:** Полная информация о вашем телефоне и часах Wear OS.

**Полное описание:**

DeviceInfo показывает всё, что Android сообщает приложению об устройстве, на котором оно работает, - на телефоне и на часах Wear OS.

На телефоне
- Сгруппированные сворачиваемые разделы: Приложение, Батарея, Камеры, Устройство, Экран, Оборудование, Локаль, Мультимедиа и аудио, Память, Сеть, ОС, Датчики, Хранилище, Система, Время и Пользователь. Группы остаются такими, какими вы их оставили.
- Батарея: скорость зарядки в мА и ваттах, профиль питания, номинальный профиль, оценка времени до полного заряда и оценка оставшейся работы.
- Копируйте, сохраняйте или отправляйте весь отчёт либо копируйте один раздел. Значения, по которым можно опознать устройство в сети, - хеш подписи, локальные адреса и пути монтирования, - скрыты в обычной копии.
- Размер интерфейса: 100, 115, 130 или 150 процентов для текста, значков и областей касания сразу, отдельно от размера текста Android.
- Цветовая тема: следование системной светлой или тёмной палитре индиго, фиксация светлой или тёмной темы либо одна из шести цветных палитр, включая тёмно-зелёную.

На часах
- Разделы для беглого взгляда: Устройство, Приложение, Память, Хранилище, Телефон, Состояние, Датчики, Wi-Fi и Окружение. Часы запоминают, какие группы вы оставили открытыми.
- Размер интерфейса: одна кнопка переключает весь экран между 100, 115, 130 и 150 процентами.
- Цветовая тема: стандартная палитра индиго или одна из восьми тёмных и светлых палитр.
- Время и заряд батареи в верхней части экрана; прокрутка колёсиком или безелем.
- «Отправить на телефон» передаёт отчёт часов на сопряжённый телефон, который сохраняет его и показывает уведомление, открывающее отчёт или позволяющее поделиться им.

Приватность по построению
- Ни учётной записи, ни сервера, ни телеметрии, ни рекламы. У приложений нет разрешения на доступ к интернету; показанное остаётся на устройстве, пока вы сами не скопируете, не сохраните, не отправите это.
- Открытый исходный код по лицензии MIT.

Приложения говорят на 13 языках: английском, арабском, бенгальском, испанском, итальянском, китайском (упрощённом), немецком, португальском, русском, украинском, урду, французском и хинди.

**Что нового (текущий выпуск):**
- 13 языков на телефоне и часах
- Цветовые темы на обоих
- Новый вид на телефоне: разделы отчёта ровной сеткой
- Часы: время и заряд вверху, прокрутка колёсиком или безелем, удобнее на круглых экранах
- Окно «О программе» на обоих
- Новый значок и фирменный экран запуска

## Ukrainian (uk)

**Назва:** DeviceInfo

**Короткий опис:** Повна інформація про ваш телефон і годинник Wear OS.

**Повний опис:**

DeviceInfo показує все, що Android повідомляє застосунку про пристрій, на якому він працює, - на телефоні та на годиннику Wear OS.

На телефоні
- Згруповані розділи, що згортаються: Застосунок, Батарея, Камери, Пристрій, Екран, Обладнання, Локаль, Мультимедіа та аудіо, Пам'ять, Мережа, ОС, Датчики, Сховище, Система, Час і Користувач. Групи лишаються такими, якими ви їх залишили.
- Батарея: швидкість заряджання в мА та ватах, профіль живлення, номінальний профіль, оцінка часу до повного заряду й оцінка залишку роботи.
- Копіюйте, зберігайте або надсилайте весь звіт чи копіюйте один розділ. Значення, за якими можна впізнати пристрій у мережі, - хеш підпису, локальні адреси й шляхи монтування, - приховані у звичайній копії.
- Розмір інтерфейсу: 100, 115, 130 або 150 відсотків для тексту, значків і областей дотику разом, окремо від розміру тексту Android.
- Колірна тема: наслідування системної світлої або темної палітри індиго, фіксація світлої чи темної теми або одна із шести кольорових палітр, включно з темно-зеленою.

На годиннику
- Розділи для побіжного погляду: Пристрій, Програма, Пам'ять, Сховище, Телефон, Стан, Датчики, Wi-Fi і Оточення. Годинник запам'ятовує, які групи ви залишили відкритими.
- Розмір інтерфейсу: одна кнопка перемикає весь екран між 100, 115, 130 і 150 відсотками.
- Колірна тема: стандартна палітра індиго або одна з восьми темних і світлих палітр.
- Час і заряд батареї у верхній частині екрана; прокручування коронкою або безелем.
- «Надіслати на телефон» передає звіт годинника на спарений телефон, який зберігає його й показує сповіщення, що відкриває звіт або дає змогу поділитися ним.

Приватність за побудовою
- Жодного облікового запису, сервера, телеметрії чи реклами. Застосунки не мають дозволу на доступ до інтернету; показане лишається на пристрої, доки ви самі не скопіюєте, не збережете, не надішлете це.
- Відкритий початковий код за ліцензією MIT.

Застосунки розмовляють 13 мовами: англійською, арабською, бенгальською, гінді, іспанською, італійською, китайською (спрощеною), німецькою, португальською, російською, українською, урду та французькою.

**Що нового (поточний випуск):**
- 13 мов на телефоні та годиннику
- Колірні теми на обох
- Новий вигляд на телефоні: розділи звіту рівною сіткою
- Годинник: час і заряд угорі, прокручування коронкою або безелем, зручніше на круглих екранах
- Вікно «Про програму» на обох
- Новий значок і фірмовий екран запуску
