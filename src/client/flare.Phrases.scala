                                                                                                  /*
┏━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━┓
┃                                                                                                  ┃
┃                                                                                                  ┃
┃                                                                                                  ┃
┃                                            F L A I R                                             ┃
┃                                                                                                  ┃
┃                                       a linter for Scala 3                                       ┃
┃                                                                                                  ┃
┃                                                                                                  ┃
┃                                                                                                  ┃
┃                                                                                                  ┃
┃   Flare, version 0.2.1.                                                                          ┃
┃   © Copyright 2025-26 Jon Pretty, Propensive OÜ.                                                 ┃
┃                                                                                                  ┃
┃   The primary distribution site is:                                                              ┃
┃                                                                                                  ┃
┃       https://propensive.dev/flare/                                                              ┃
┃                                                                                                  ┃
┃   Licensed under the Apache License, Version 2.0 (the "License"); you may not use this           ┃
┃   file except in compliance with the License. You may obtain a copy of the License at            ┃
┃                                                                                                  ┃
┃       https://www.apache.org/licenses/LICENSE-2.0                                                ┃
┃                                                                                                  ┃
┃   Unless required by applicable law or agreed to in writing, software distributed under          ┃
┃   the License is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF            ┃
┃   ANY KIND, either express or implied. See the License for the specific language                 ┃
┃   governing permissions and limitations under the License.                                       ┃
┃                                                                                                  ┃
┃                                                                                                  ┃
┗━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━┛
                                                                                                  */
package flare

import soundness.*

// Flare's own words, in each language its dashboard is written in: what it says around a check's
// findings and a profile's census, as distinct from what a rule or the compiler says of a source,
// which is in English alone, as is everything Flare prints to a terminal or writes to a record.
// Each is read under the reader's `Locale`, as `Phrases.profiles()`.
//
// No `Locale` is in scope here, and none should be: `|` on a `Polyglot` picks one language at
// once where it finds one.
object Phrases:
  import pyrocosm.Tongue.{it, pt, ru, zh, ja}

  // The languages Flare's dashboard is written in: those Pyrocosm's interface is.
  type Spoken = en & fr & de & es & it & pt & pl & ru & zh & ja & tr & id & ko
  type Phrase = Polyglot[Text, Spoken]

  // Turkish, Indonesian and Korean, as `pyrocosm.Tongue` has Italian and the rest, until the
  // Pyrocosm this is built against has them too.
  object tr extends cosmopolite.Language(t"tr") { type Code = tr }
  trait tr

  object id extends cosmopolite.Language(t"id") { type Code = id }
  trait id

  object ko extends cosmopolite.Language(t"ko") { type Code = ko }
  trait ko

  private val tongues: List[cosmopolite.Language { type Code >: Spoken }] =
    List(en, fr, de, es, it, pt, pl, ru, zh, ja, tr, id, ko)

  val spoken: List[Text] = tongues.map(_.code)

  val english: Locale[Spoken] = Locale(en)

  // The locale Flare's words are read in, for a language a reader would have: its own, where
  // Flare has words for it, as `fr` for `fr-CA`; English otherwise.
  def locale(tongue: Optional[Text]): Locale[Spoken] =
    val code: Text = tongue.let(_.cut(t"-").head).let(_.lower).or(t"en")
    Locale(tongues.seek(_.code == code).or(en))

  // The panels, their headings and the one control.
  val profiles: Phrase =
    en(t"Profiles") | fr(t"Profils") | de(t"Profile") | es(t"Perfiles") | it(t"Profili") |
      pt(t"Perfis") | pl(t"Profile") | ru(t"Профили") | zh(t"配置档") | ja(t"プロファイル") |
      tr(t"Profiller") | id(t"Profil") | ko(t"프로필")

  val summary: Phrase =
    en(t"Summary") | fr(t"Résumé") | de(t"Zusammenfassung") | es(t"Resumen") | it(t"Riepilogo") |
      pt(t"Resumo") | pl(t"Podsumowanie") | ru(t"Сводка") | zh(t"摘要") | ja(t"概要") | tr(t"Özet") |
      id(t"Ringkasan") | ko(t"요약")

  val rules: Phrase =
    en(t"Rules") | fr(t"Règles") | de(t"Regeln") | es(t"Reglas") | it(t"Regole") | pt(t"Regras") |
      pl(t"Reguły") | ru(t"Правила") | zh(t"规则") | ja(t"ルール") | tr(t"Kurallar") | id(t"Aturan") |
      ko(t"규칙")

  val census: Phrase =
    en(t"Census") | fr(t"Recensement") | de(t"Zählung") | es(t"Censo") | it(t"Censimento") |
      pt(t"Censo") | pl(t"Spis") | ru(t"Перепись") | zh(t"普查") | ja(t"センサス") | tr(t"Sayım") |
      id(t"Sensus") | ko(t"센서스")

  val check: Phrase =
    en(t"Check") | fr(t"Vérifier") | de(t"Prüfen") | es(t"Comprobar") | it(t"Verifica") |
      pt(t"Verificar") | pl(t"Sprawdź") | ru(t"Проверить") | zh(t"检查") | ja(t"チェック") |
      tr(t"Denetle") | id(t"Periksa") | ko(t"검사")

  // What the findings say before a check, and where no project is known.
  val choose: Phrase =
    en(t"Choose a profile and press Check.") |
      fr(t"Choisissez un profil et appuyez sur Vérifier.") |
      de(t"Wählen Sie ein Profil und drücken Sie Prüfen.") |
      es(t"Elija un perfil y pulse Comprobar.") | it(t"Scegli un profilo e premi Verifica.") |
      pt(t"Escolha um perfil e pressione Verificar.") | pl(t"Wybierz profil i naciśnij Sprawdź.") |
      ru(t"Выберите профиль и нажмите «Проверить».") | zh(t"选择一个配置档并按“检查”。") |
      ja(t"プロファイルを選び、「チェック」を押してください。") | tr(t"Bir profil seçin ve Denetle'ye basın.") |
      id(t"Pilih sebuah profil dan tekan Periksa.") | ko(t"프로필을 고르고 ‘검사’를 누르세요.")

  val noProject: Phrase =
    en(t"No project yet: run flare in one, and its profiles appear here.") |
      fr(t"Pas encore de projet : lancez flare dans un projet, et ses profils apparaissent ici.") |
      de(t"Noch kein Projekt: Führen Sie flare in einem aus, und seine Profile erscheinen hier.") |
      es(t"Aún no hay ningún proyecto: ejecute flare en uno y sus perfiles aparecerán aquí.") |
      it(t"Ancora nessun progetto: esegui flare in un progetto e i suoi profili appariranno qui.") |
      pt(t"Ainda não há projeto: execute flare em um e seus perfis aparecerão aqui.") |
      pl(t"Nie ma jeszcze projektu: uruchom flare w projekcie, a jego profile pojawią się tutaj.") |
      ru(t"Проектов пока нет: запустите flare в проекте, и его профили появятся здесь.") |
      zh(t"暂无项目：在某个项目中运行 flare，其配置档就会显示在这里。") |
      ja(t"プロジェクトはまだありません。プロジェクトで flare を実行すると、そのプロファイルがここに表示されます。") |
      tr(t"Henüz proje yok: bir projede flare çalıştırın; profilleri burada görünür.") |
      id(t"Belum ada proyek: jalankan flare di sebuah proyek, dan profilnya akan muncul di sini.") |
      ko(t"아직 프로젝트가 없습니다. 프로젝트에서 flare를 실행하면 해당 프로필이 여기에 표시됩니다.")

  // A check in flight: the activity's label, and the stage its gauge is captioned with.
  def checkingProfile(profile: Text): Phrase =
    en(t"Checking $profile") | fr(t"Vérification de $profile") | de(t"Prüfe $profile") |
      es(t"Comprobando $profile") | it(t"Verifica di $profile") | pt(t"Verificando $profile") |
      pl(t"Sprawdzanie: $profile") | ru(t"Проверка: $profile") | zh(t"正在检查 $profile") |
      ja(t"$profile をチェック中") | tr(t"$profile denetleniyor") | id(t"Memeriksa $profile") |
      ko(t"$profile 검사 중")

  val starting: Phrase =
    en(t"Starting") | fr(t"Démarrage") | de(t"Starte") | es(t"Iniciando") | it(t"Avvio") |
      pt(t"Iniciando") | pl(t"Uruchamianie") | ru(t"Запуск") | zh(t"正在启动") | ja(t"開始中") |
      tr(t"Başlatılıyor") | id(t"Memulai") | ko(t"시작 중")

  val checking: Phrase =
    en(t"Checking") | fr(t"Vérification") | de(t"Prüfe") | es(t"Comprobando") | it(t"Verifica") |
      pt(t"Verificando") | pl(t"Sprawdzanie") | ru(t"Проверка") | zh(t"正在检查") | ja(t"チェック中") |
      tr(t"Denetleniyor") | id(t"Memeriksa") | ko(t"검사 중")

  // A check which could not be made. Why — the configuration's own errors, an exception's
  // message — is said as it was reported, in English.
  def unusableProfile(name: Text): Phrase =
    en(t"Profile `$name` could not be used") | fr(t"Le profil `$name` n'a pas pu être utilisé") |
      de(t"Das Profil `$name` konnte nicht verwendet werden") |
      es(t"No se pudo usar el perfil `$name`") | it(t"Impossibile usare il profilo `$name`") |
      pt(t"Não foi possível usar o perfil `$name`") | pl(t"Nie można użyć profilu `$name`") |
      ru(t"Не удалось использовать профиль `$name`") | zh(t"无法使用配置档 `$name`") |
      ja(t"プロファイル `$name` を使用できませんでした") | tr(t"`$name` profili kullanılamadı") |
      id(t"Profil `$name` tidak dapat digunakan") | ko(t"프로필 `$name`을(를) 사용할 수 없습니다")

  def undefinedProfile(profile: Text, root: Text): Phrase =
    en(t"The profile `$profile` is no longer defined in $root") |
      fr(t"Le profil `$profile` n'est plus défini dans $root") |
      de(t"Das Profil `$profile` ist in $root nicht mehr definiert") |
      es(t"El perfil `$profile` ya no está definido en $root") |
      it(t"Il profilo `$profile` non è più definito in $root") |
      pt(t"O perfil `$profile` não está mais definido em $root") |
      pl(t"Profil `$profile` nie jest już zdefiniowany w $root") |
      ru(t"Профиль `$profile` больше не определён в $root") | zh(t"配置档 `$profile` 已不在 $root 中定义") |
      ja(t"プロファイル `$profile` は $root でもう定義されていません") |
      tr(t"`$profile` profili artık $root içinde tanımlı değil") |
      id(t"Profil `$profile` tidak lagi didefinisikan di $root") |
      ko(t"프로필 `$profile`은(는) 더 이상 ${root}에 정의되어 있지 않습니다")

  def unusableFile(file: Text): Phrase =
    en(t"$file could not be used") | fr(t"$file n'a pas pu être utilisé") |
      de(t"$file konnte nicht verwendet werden") | es(t"No se pudo usar $file") |
      it(t"Impossibile usare $file") | pt(t"Não foi possível usar $file") |
      pl(t"Nie można użyć pliku $file") | ru(t"Не удалось использовать $file") | zh(t"无法使用 $file") |
      ja(t"$file を使用できませんでした") | tr(t"$file kullanılamadı") | id(t"$file tidak dapat digunakan") |
      ko(t"${file}을(를) 사용할 수 없습니다")

  def checkFailed(reason: Text): Phrase =
    en(t"The check failed: $reason") | fr(t"La vérification a échoué : $reason") |
      de(t"Die Prüfung ist fehlgeschlagen: $reason") | es(t"La comprobación falló: $reason") |
      it(t"La verifica non è riuscita: $reason") | pt(t"A verificação falhou: $reason") |
      pl(t"Sprawdzanie nie powiodło się: $reason") | ru(t"Проверка не удалась: $reason") |
      zh(t"检查失败：$reason") | ja(t"チェックに失敗しました：$reason") | tr(t"Denetim başarısız oldu: $reason") |
      id(t"Pemeriksaan gagal: $reason") | ko(t"검사에 실패했습니다: $reason")

  // A check's outcome: its verdict, then how many findings in how many files, each count a
  // figure of its own between these words.
  val noViolations: Phrase =
    en(t"No violations") | fr(t"Aucune infraction") | de(t"Keine Verstöße") |
      es(t"Sin infracciones") | it(t"Nessuna violazione") | pt(t"Nenhuma violação") |
      pl(t"Brak naruszeń") | ru(t"Нарушений нет") | zh(t"没有违规") | ja(t"違反なし") | tr(t"İhlal yok") |
      id(t"Tidak ada pelanggaran") | ko(t"위반 없음")

  val errors: Phrase =
    en(t"Errors") | fr(t"Erreurs") | de(t"Fehler") | es(t"Errores") | it(t"Errori") | pt(t"Erros") |
      pl(t"Błędy") | ru(t"Ошибки") | zh(t"错误") | ja(t"エラー") | tr(t"Hatalar") | id(t"Galat") |
      ko(t"오류")

  val warnings: Phrase =
    en(t"Warnings") | fr(t"Avertissements") | de(t"Warnungen") | es(t"Advertencias") |
      it(t"Avvisi") | pt(t"Avisos") | pl(t"Ostrzeżenia") | ru(t"Предупреждения") | zh(t"警告") |
      ja(t"警告") | tr(t"Uyarılar") | id(t"Peringatan") | ko(t"경고")

  val findingsBefore: Phrase =
    en(t"") | fr(t"") | de(t"") | es(t"") | it(t"") | pt(t"") | pl(t"Znaleziska: ") |
      ru(t"Находок: ") | zh(t"") | ja(t"") | tr(t"") | id(t"") | ko(t"")

  val findingsBetween: Phrase =
    en(t" findings in ") | fr(t" constats dans ") | de(t" Befunde in ") | es(t" hallazgos en ") |
      it(t" rilevamenti in ") | pt(t" ocorrências em ") | pl(t"; pliki: ") | ru(t"; файлов: ") |
      zh(t" 处发现，共 ") | ja(t" 件の指摘、") | tr(t" bulgu, ") | id(t" temuan dalam ") | ko(t"건 발견, 파일 ")

  val findingsAfter: Phrase =
    en(t" files") | fr(t" fichiers") | de(t" Dateien") | es(t" archivos") | it(t" file") |
      pt(t" arquivos") | pl(t"") | ru(t"") | zh(t" 个文件") | ja(t" 個のファイル") | tr(t" dosyada") |
      id(t" berkas") | ko(t"개")

  def noViolationsIn(files: Text): Phrase =
    en(t"No violations in $files files") | fr(t"Aucune infraction dans $files fichiers") |
      de(t"Keine Verstöße in $files Dateien") | es(t"Ninguna infracción en $files archivos") |
      it(t"Nessuna violazione in $files file") | pt(t"Nenhuma violação em $files arquivos") |
      pl(t"Brak naruszeń; liczba plików: $files") | ru(t"Нарушений нет; файлов: $files") |
      zh(t"$files 个文件中没有违规") | ja(t"$files 個のファイルに違反はありません") | tr(t"$files dosyada ihlal yok") |
      id(t"Tidak ada pelanggaran dalam $files berkas") | ko(t"파일 ${files}개에 위반 없음")

  def violationsIn(count: Text, files: Text): Phrase =
    en(t"$count violations in $files files") | fr(t"$count infractions dans $files fichiers") |
      de(t"$count Verstöße in $files Dateien") | es(t"$count infracciones en $files archivos") |
      it(t"$count violazioni in $files file") | pt(t"$count violações em $files arquivos") |
      pl(t"Naruszenia: $count; pliki: $files") | ru(t"Нарушений: $count; файлов: $files") |
      zh(t"$files 个文件中有 $count 处违规") | ja(t"$files 個のファイルに $count 件の違反") |
      tr(t"$files dosyada $count ihlal") | id(t"$count pelanggaran dalam $files berkas") |
      ko(t"파일 ${files}개에 위반 ${count}건")

  def nothingUnder(rule: Text): Phrase =
    en(t"Nothing under the rule $rule") | fr(t"Rien sous la règle $rule") |
      de(t"Nichts unter der Regel $rule") | es(t"Nada bajo la regla $rule") |
      it(t"Nulla sotto la regola $rule") | pt(t"Nada sob a regra $rule") |
      pl(t"Nic dla reguły $rule") | ru(t"По правилу $rule ничего нет") | zh(t"规则 $rule 下没有内容") |
      ja(t"ルール $rule に該当するものはありません") | tr(t"$rule kuralı için bir şey yok") |
      id(t"Tidak ada apa pun di bawah aturan $rule") | ko(t"규칙 ${rule}에 해당하는 것이 없습니다")

  // The table of the rules which fired.
  val rule: Phrase =
    en(t"Rule") | fr(t"Règle") | de(t"Regel") | es(t"Regla") | it(t"Regola") | pt(t"Regra") |
      pl(t"Reguła") | ru(t"Правило") | zh(t"规则") | ja(t"ルール") | tr(t"Kural") | id(t"Aturan") |
      ko(t"규칙")

  val count: Phrase =
    en(t"Count") | fr(t"Nombre") | de(t"Anzahl") | es(t"Cantidad") | it(t"Conteggio") |
      pt(t"Contagem") | pl(t"Liczba") | ru(t"Количество") | zh(t"数量") | ja(t"件数") | tr(t"Sayı") |
      id(t"Jumlah") | ko(t"개수")

  val severity: Phrase =
    en(t"Severity") | fr(t"Gravité") | de(t"Schweregrad") | es(t"Gravedad") | it(t"Gravità") |
      pt(t"Gravidade") | pl(t"Waga") | ru(t"Серьёзность") | zh(t"严重程度") | ja(t"重大度") |
      tr(t"Önem derecesi") | id(t"Tingkat keparahan") | ko(t"심각도")

  val error: Phrase =
    en(t"error") | fr(t"erreur") | de(t"Fehler") | es(t"error") | it(t"errore") | pt(t"erro") |
      pl(t"błąd") | ru(t"ошибка") | zh(t"错误") | ja(t"エラー") | tr(t"hata") | id(t"galat") |
      ko(t"오류")

  val warning: Phrase =
    en(t"warning") | fr(t"avertissement") | de(t"Warnung") | es(t"advertencia") | it(t"avviso") |
      pt(t"aviso") | pl(t"ostrzeżenie") | ru(t"предупреждение") | zh(t"警告") | ja(t"警告") |
      tr(t"uyarı") | id(t"peringatan") | ko(t"경고")

  // The census: what is said where none is recorded, before the command which records one and
  // after it; the columns every measurement has; and how many measurements there are.
  def noCensusBefore(profile: Text): Phrase =
    en(t"No census is recorded for $profile; ") |
      fr(t"Aucun recensement n'est enregistré pour $profile ; ") |
      de(t"Für $profile ist keine Zählung aufgezeichnet; ") |
      es(t"No hay ningún censo registrado para $profile; ") |
      it(t"Nessun censimento è registrato per $profile; ") |
      pt(t"Nenhum censo está registrado para $profile; ") |
      pl(t"Dla $profile nie zapisano żadnego spisu; ") |
      ru(t"Для $profile перепись не записана; ") | zh(t"尚未为 $profile 记录普查；") |
      ja(t"$profile のセンサスは記録されていません。") | tr(t"$profile için kayıtlı bir sayım yok; ") |
      id(t"Belum ada sensus yang tercatat untuk $profile; ") |
      ko(t"${profile}에 대해 기록된 센서스가 없습니다. ")

  val noCensusAfter: Phrase =
    en(t" records one.") | fr(t" en enregistre un.") | de(t" zeichnet eine auf.") |
      es(t" registra uno.") | it(t" ne registra uno.") | pt(t" registra um.") |
      pl(t" zapisuje go.") | ru(t" записывает её.") | zh(t" 会记录一次。") | ja(t" で記録できます。") |
      tr(t" bir tane kaydeder.") | id(t" mencatatnya.") | ko(t" 명령으로 기록합니다.")

  val commit: Phrase =
    en(t"Commit") | fr(t"Commit") | de(t"Commit") | es(t"Commit") | it(t"Commit") | pt(t"Commit") |
      pl(t"Commit") | ru(t"Коммит") | zh(t"提交") | ja(t"コミット") | tr(t"Commit") | id(t"Commit") |
      ko(t"커밋")

  val committed: Phrase =
    en(t"Committed") | fr(t"Date du commit") | de(t"Commit-Datum") | es(t"Fecha del commit") |
      it(t"Data del commit") | pt(t"Data do commit") | pl(t"Data commita") | ru(t"Дата коммита") |
      zh(t"提交时间") | ja(t"コミット日時") | tr(t"Commit tarihi") | id(t"Waktu commit") | ko(t"커밋 시각")

  def measurements(count: Int): Phrase =
    if count == 1 then
      en(t"1 measurement over the latest 200 commits") |
        fr(t"1 mesure sur les 200 derniers commits") |
        de(t"1 Messung über die letzten 200 Commits") |
        es(t"1 medición en los últimos 200 commits") |
        it(t"1 misurazione sugli ultimi 200 commit") | pt(t"1 medição nos últimos 200 commits") |
        pl(t"Pomiary w ostatnich 200 commitach: 1") |
        ru(t"Измерений за последние 200 коммитов: 1") | zh(t"最近 200 次提交中有 1 次测量") |
        ja(t"直近 200 コミットで 1 回の測定") | tr(t"Son 200 commit içinde 1 ölçüm") |
        id(t"1 pengukuran dalam 200 commit terakhir") | ko(t"최근 커밋 200개 중 측정 1회")
    else
      en(t"${count.show} measurements over the latest 200 commits") |
        fr(t"${count.show} mesures sur les 200 derniers commits") |
        de(t"${count.show} Messungen über die letzten 200 Commits") |
        es(t"${count.show} mediciones en los últimos 200 commits") |
        it(t"${count.show} misurazioni sugli ultimi 200 commit") |
        pt(t"${count.show} medições nos últimos 200 commits") |
        pl(t"Pomiary w ostatnich 200 commitach: ${count.show}") |
        ru(t"Измерений за последние 200 коммитов: ${count.show}") |
        zh(t"最近 200 次提交中有 ${count.show} 次测量") | ja(t"直近 200 コミットで ${count.show} 回の測定") |
        tr(t"Son 200 commit içinde ${count.show} ölçüm") |
        id(t"${count.show} pengukuran dalam 200 commit terakhir") |
        ko(t"최근 커밋 200개 중 측정 ${count.show}회")
