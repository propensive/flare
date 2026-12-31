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

// `Report` here is Flare's own: the umbrella import leaves out probably's, which reaches the
// classpath through anthology.
import soundness.{Report as _, *}
import dysasymptotics.linearSize
import pyrocosm.{Action, Actions, Activity, Audience, Block, Control, Event, Hints, Inline}
import pyrocosm.{Interface, Job, Jobs, Live, Panel}
import pyrocosm.{Timing, Tone, Tongue, Tool, WebService, hints}

// The dashboard as the web front-end `Tool` serves from the daemon: launched once, for as long
// as the daemon lives, when a config says `serve`, and stopped by `flare quit`. It is served
// behind the machine's Pyrocosm hub, at `/flare/` on the hub's origin (8090), from a port of its
// own the hub reaches it by; a `port` in a config serves it on that port too. `flare serve`
// remains the interactive way to serve it, from a terminal.
object Dashboard:
  // Where the dashboard on `port` is found.
  def address(port: Int): Text = Flare.address(port)

  // Served until `stop`, as every tool's web front-end is (`WebService`): the ticker drives the
  // dashboard a few times a second for as long as the front-end runs, which is what notices a
  // project newly registered, starts a requested check, and reads a selected profile's census;
  // nothing runs on the front-end's threads. A check is long, and is run on neither: each is a
  // task of its own under the serving's monitor (`starting`), so that the ticker goes on
  // drawing the dashboard while it runs. Each session's dashboard is built for whoever it is
  // for, and says Flare's words in the language Pyrocosm's own are said in to them: the first
  // of their languages it has, a region's as its language's, and English where it has none.
  // The fallback is the one `WebService` has by default, said here because that default is
  // not accepted from another build since Proscala 1.13: it is inferred a type for a request
  // whose body's capture is not the one the parameter asks for.
  val web: Tool.Web =
    WebService.prepared
      ( setup    = starting,
        fallback = (_: Start, _: Http.Request) => Unset ):

      (start: Start, audience: Audience) =>
        val dashboard = Dashboard(audience.locale(), start)
        WebService.Session(dashboard.interface, dashboard.handle, () => dashboard.tick())

  // How a dashboard starts work which is too long for its ticker.
  type Start = (() => Unit) -> Unit

  // Work begun as a task of the serving, which outlives the tick that asked for it and ends
  // with the serving. It is made once for a serving and kept by its sessions, and the work
  // is a dashboard's own, which lives as long as its session: both are vouched pure, as what
  // a front-end keeps is.
  private def starting(using Monitor, Probate): Start =
    scala.caps.unsafe.unsafeAssumePure: (work: () => Unit) =>
      val task: () -> Unit = scala.caps.unsafe.unsafeAssumePure(work)
      async(task())
      ()

  // The projects the daemon has seen, by root: every invocation registers the configuration it
  // loads, so the dashboard offers each project's profiles whichever shell flare was run from,
  // and a configuration edited since is replaced by the next invocation, or by a check.
  private val projects: Registry.Shared[Text, Workspace.Config] = Registry.Shared()

  def register(config: Workspace.Config): Unit = projects(_(config.root) = config)

  // Bumped whenever a census may have been recorded — by `flare metrics`, in any shell — so
  // that a dashboard showing that profile reads it again.
  private val edition0: Atomic[Long] = Atomic(0L)
  def edition: Long = edition0()
  def measured(): Unit = edition0.since(_ + 1L)

  def known: List[Workspace.Config] =
    val registered: List[Workspace.Config] = projects(_.snapshot()).to[List].map(_(1))
    List.from(registered.stdlib.sortBy(_.root.s))

// The dashboard: every known project's profiles to choose from; the chosen profile's latest
// check — its findings as they arrive, then filtered by rule — and its summary: the rules that
// fired, and the census `flare metrics` has recorded for it, commit by commit. Its own words are
// said in its reader's language (`locale`); what a rule says of a source, a profile's and an
// indicator's name, and why a configuration could not be used are as they were written.
//
// `start` begins a check; by default it is run where it is asked for, which is right only for
// a dashboard nothing ticks.
final class Dashboard
  ( locale: Locale[Tongue.Chrome] = Tongue.english,
    start:  Dashboard.Start       = (work: () => Unit) => work() ):

  private given Locale[Tongue.Chrome] = locale

  // A profile in a project, as the navigation offers it.
  private case class Target(root: Text, profile: Text) derives Discernible

  // The latest check, with the name it had while it ran, which it has since given back: what
  // it was called, for whoever saw it as a job or an activity.
  private case class Checked
    ( name:     Text,
      config:   Workspace.Config,
      profile:  Workspace.Profile,
      outcome:  Checking.Outcome,
      finished: Instant over Unix )

  // The action of each profile the navigation offers, and of each rule it lists: the same
  // for as long as the dashboard lives, and found again by the action when it is pressed.
  private val profileActions: Actions.Keyed[Target] =
    Actions.Keyed: (target: Target) => t"${target.root}:${target.profile}"

  private val ruleActions: Actions.Keyed[Text] = Actions.Keyed(identity(_))
  private val checkAction: Action = Action(t"check")

  @scala.caps.unsafe.untrackedCaptures
  @volatile
  private var selected: Optional[Target] = Unset

  @scala.caps.unsafe.untrackedCaptures
  @volatile
  private var filter: Optional[Text] = Unset

  @scala.caps.unsafe.untrackedCaptures
  @volatile
  private var requested: Boolean = false

  @scala.caps.unsafe.untrackedCaptures
  @volatile
  private var running: Boolean = false

  @scala.caps.unsafe.untrackedCaptures
  @volatile
  private var checked: Optional[Checked] = Unset

  // The census read for the selected profile, so that git is asked once per selection, and
  // again only when a measurement may have been recorded since.
  @scala.caps.unsafe.untrackedCaptures
  @volatile
  private var census: Optional[(Target, Long, List[Census.Record])] = Unset

  val navigation: Live[Sequence[Block]] = Live(Sequence())

  val findings: Live[Sequence[Block]] =
    Live(Sequence(Block.paragraph(Phrases.choose())))

  val summary: Live[Sequence[Block]] = Live(Sequence())
  val enabled: Live[Boolean] = Live(true)

  val interface: Interface =
    Interface
      ( Inline.text(t"flare"),
        List
          ( Panel
              ( Panel.Id(t"profiles"),
                Panel.Role.Navigation,
                Inline.text(Phrases.profiles()),
                navigation,
                Panel.Priority.Important ),
            Panel
              ( Panel.Id(t"findings"),
                Panel.Role.Primary,
                Unset,
                findings,
                Panel.Priority.Essential,
                hints = Hints(hints.Follow) ),
            Panel
              ( Panel.Id(t"summary"),
                Panel.Role.Primary,
                Inline.text(Phrases.summary()),
                summary,
                Panel.Priority.Important ) ),
        controls = List(Control.Button(Inline.text(Phrases.check()), checkAction, enabled)) )

  def handle(event: Event): Unit = event match
    case Event.Pressed(action) if action == checkAction =>
      if !running then requested = true

    case Event.Pressed(action) =>
      profileActions.key(action) match
        case target: Target =>
          selected = target
          filter = Unset
          showFindings()
          refresh()

        case _ =>
          ruleActions.key(action).let: (rule: Text) =>
            filter = if filter == rule then Unset else rule
            showFindings()
            refresh()

    case _ =>
      ()

  // The serving loop's beat: a selection where there is none yet, a requested check begun,
  // the selection's census, and whatever the navigation and summary must now show. The check
  // is only begun here: it is `start`'s to run, so the beat goes on while it does.
  def tick(): Unit =
    if selected.absent then
      Dashboard.known.head.let: (config: Workspace.Config) =>
        config.profiles.head.let: (profile: Workspace.Profile) =>
          selected = Target(config.root, profile.name)

    if requested && !running then
      requested = false

      selected.let: (target: Target) =>
        running = true

        start: () =>
          check(target)

    selected.let: (target: Target) =>
      val edition: Long = Dashboard.edition

      val current: Boolean =
        census.lay(false): (entry: (Target, Long, List[Census.Record])) =>
          entry(0) == target && entry(1) == edition

      if !current then census = (target, edition, history(target))

    refresh()

  // Rebuilds the navigation and the summary, assigning each only when it has changed, so a
  // quiet dashboard sends nothing.
  private def refresh(): Unit = synchronized:
    navigation.settle(navigationBlocks())
    summary.settle(summaryBlocks())

  private def failure(message: Text): Sequence[Block] =
    Sequence(Block.Paragraph(List(Inline.Toned(Tone.Failure, Inline.text(message)))))

  // The check in flight, as the interface's one activity: its gauge, captioned by the stage.
  // The activity has the id of the check's job, so that what shows the daemon's jobs beside
  // an interface's activities shows the check once; the job is told how far it has got too,
  // for those who see it without this page.
  // It is called by the check's name, before what it is a check of.
  private def progress
    ( job: Job, name: Text, target: Target, gauge: pyrocosm.Status, caption: Text )
  :   Unit =

    val label = Inline.text(t"$name · ${Phrases.checkingProfile(target.profile)()}")
    val activity = Activity(job.id, label, gauge, state = Inline.text(caption))
    Jobs.shared.progress(job.id, gauge, Inline.text(caption))
    interface.activities() = Sequence(activity)

  // Checks the profile, the findings scrolling into the primary panel as they are found under
  // a gauge in the masthead, then shows the whole outcome at the head of the findings. The
  // configuration is reloaded for the check, so an edit since the project was registered is
  // honoured. The check is a job of the daemon, as one a command runs is: it is seen wherever
  // the daemon's jobs are, and stops at the next file when it is called off there. It has a
  // name for as long as it runs, as a command's has (`Checking.named`).
  private def check(target: Target): Unit = Checking.named(): (name: Text) =>
    running = true
    enabled() = false
    filter = Unset
    findings() = Sequence()
    val called: Atomic[Boolean] = Atomic(false)
    val job: Job = Checking.begin(name, target.profile, t"dashboard", called)
    var ended: Job.Outcome = Job.Outcome.Failed
    progress(job, name, target, pyrocosm.Status.Indeterminate(), Phrases.starting())

    try
      // The daemon's own environment says where the user's configuration is: a check asked for
      // from a browser has no invocation whose environment it could be.
      import environments.javaBaseEnvironment

      Workspace.load(target.root) match
        case Workspace.Outcome.Loaded(config) =>
          Dashboard.register(config)

          config.profile(target.profile) match
            case profile: Workspace.Profile =>
              val plugin = config.pluginConfig(profile)

              if !plugin.errors.nil then
                val heading = Inline.text(Phrases.unusableProfile(profile.name)())
                val reasons = plugin.errors.map(Block.paragraph)
                findings() = Sequence(Block.Notice(Tone.Failure, heading, reasons))
              else
                val files = safely(Sources.expand(config.root, profile, Nil)).or(Nil)

                val sink: Checking.Sink = new Checking.Sink:
                  def aborted: Boolean = called()

                  // The stage is the checker's to name, in English, for a terminal; it has
                  // one, which is said here in the reader's language.
                  def gauge(status0: pyrocosm.Status, caption: Text): Unit =
                    progress(job, name, target, status0, Phrases.checking())

                  def found(finding: Report.Finding, text: Text): Unit =
                    findings.append(Report.excerpt(config.root, finding, text))

                val outcome = Checking.run(profile, plugin.config, files, sink)

                ended =
                  if called() then Job.Outcome.Cancelled
                  else if outcome.errors then Job.Outcome.Failed
                  else Job.Outcome.Succeeded

                checked = Checked(name, config, profile, outcome, now())
                showFindings()

            case _ =>
              findings() = failure(Phrases.undefinedProfile(target.profile, target.root)())

        case Workspace.Outcome.Missing =>
          val label = pyrocosm.Bolts(FlareBolts.client, 1, 1).label
          findings() = failure(t"$label No .pyrocosm/flare/config.tel was found at ${target.root}")

        case Workspace.Outcome.Invalid(faults) =>
          val notices: List[Block] = faults.map: (fault: Workspace.Fault) =>
            val heading = Inline.text(Phrases.unusableFile(fault.file)())
            Block.Notice(Tone.Failure, heading, fault.errors.map(Block.paragraph))

          findings() = notices.to[Sequence]

    catch case error: Exception =>
      val reason = Optional(error.getMessage).let(_.tt).or(error.getClass.getName.nn.tt)
      findings() = failure(Phrases.checkFailed(reason)())

    finally
      Jobs.shared.finish(job.id, ended)
      interface.activities() = Sequence()
      running = false
      enabled() = true

  // The findings of the latest check, every one or those under the filtering rule, headed by
  // the outcome in a line: how many findings, in how many files, what the check was called,
  // of which profile, when.
  private def showFindings(): Unit = checked.let: (last: Checked) =>
    val texts: Map[Text, Text] = last.outcome.texts
    val all: List[Report.Finding] = last.outcome.all
    val shown: List[Report.Finding] = filter.lay(all): (rule: Text) => all.filter(_.rule == rule)

    val listed: List[Block] =
      if !shown.nil then
        shown.map: (finding: Report.Finding) =>
          Report.excerpt(last.config.root, finding, texts.at(finding.path).or(t""))
      else
        val message: Text =
          filter.lay(Phrases.noViolationsIn(last.outcome.files.show)()): (rule: Text) =>
            Phrases.nothingUnder(Report.named(rule))()

        List(Block.Paragraph(List(Inline.Toned(Tone.Success, Inline.text(message)))))

    findings() = (outcome(last) :: listed).to[Sequence]

  private def outcome(last: Checked): Block =
    val all: List[Report.Finding] = last.outcome.all

    val tone: Tone =
      if last.outcome.errors then Tone.Failure else if all.nil then Tone.Success else Tone.Warning

    val verdict: Text =
      if all.nil then Phrases.noViolations()
      else if last.outcome.errors then Phrases.errors()
      else Phrases.warnings()

    Block.Paragraph
      ( List
          ( Inline.Toned(tone, Inline.text(verdict)),
            Inline.Textual(t"  ${Phrases.findingsBefore()}"),
            Inline.Numeral(all.size.toDouble, 0),
            Inline.Textual(Phrases.findingsBetween()),
            Inline.Numeral(last.outcome.files.toDouble, 0),
            Inline.Textual(t"${Phrases.findingsAfter()} · "),
            Inline.Toned(Tone.Muted, List(Inline.Textual(last.name))),
            Inline.Textual(t" · ${last.profile.name} · ${when(last.finished)}") ) )

  private def history(target: Target): List[Census.Record] =
    given WorkingDirectory = () => target.root

    val none: List[Census.Record] = Nil

    Dashboard.known.seek(_.root == target.root)
    . lay(none): (config: Workspace.Config) =>
        config.profile(target.profile).lay(none): (profile: Workspace.Profile) =>
          Repository.locate(config.root).lay(none): (repository: Repository) =>
            Census.history(repository, profile.notes.or(t"flare"), profile.name, 200)

  // When something happened, as every tool says it (`Timing.ago`), in the reader's language.
  private def when(instant: Instant over Unix): Text = Timing.ago(instant, locale)
  private def dated(millis: Long): Text = when(Instant.of[Unix](millis))

  // Every project's profiles, the selected one drawn as the chosen one, then the rules the
  // latest check found, each with its count, the filtering one drawn so too.
  private def navigationBlocks(): Sequence[Block] =
    val known: List[Workspace.Config] = Dashboard.known

    val projects: List[Block] =
      if known.nil
      then List(Block.paragraph(Phrases.noProject()))
      else known.bind[List[Block], Block, List[Block]]: (config: Workspace.Config) =>
        val name: Text = Text(config.root.s.substring(config.root.s.lastIndexOf('/') + 1).nn)

        val items: List[Block.Item] =
          config.profiles.map: (profile: Workspace.Profile) =>
            val target = Target(config.root, profile.name)
            val label: List[Inline] = Inline.text(profile.name)
            val chosen: Boolean = selected == target
            Block.Item(List(Block.Paragraph(label)), profileActions(target), selected = chosen)

        List(Block.Heading(3, Inline.text(name)), Block.Listing(false, items))

    val rules: List[Block] = checked.lay(Nil: List[Block]): (last: Checked) =>
      val all: List[Report.Finding] = last.outcome.all

      val tallies =
        all.map(_.rule).distinct.map: (rule: Text) => (rule, all.filter(_.rule == rule).size)

      val counts: List[(Text, Int)] = List.from(tallies.stdlib.sortBy(-_(1)))

      if counts.nil then Nil else
        val items: List[Block.Item] =
          counts.map: (rule: Text, count: Int) =>
            val tally = Inline.Toned(Tone.Muted, List(Inline.Numeral(count.toDouble, 0)))
            val spaced: List[Inline] = List(Inline.Textual(t" "), tally)
            val label: List[Inline] = Inline.text(Report.named(rule)) + spaced
            val chosen: Boolean = filter == rule

            Block.Item(List(Block.Paragraph(label)), ruleActions(rule), selected = chosen)

        List(Block.Heading(3, Inline.text(Phrases.rules())), Block.Listing(false, items))

    (projects + rules).to[Sequence]

  // The latest check's summary — the rules that fired, tabled and charted — and the census
  // recorded for the selected profile.
  private def summaryBlocks(): Sequence[Block] =
    val report: List[Block] = checked.lay(Nil: List[Block]): (last: Checked) =>
      val all: List[Report.Finding] = last.outcome.all
      def frequency(rule: Text): Int = all.filter(_.rule == rule).size

      val rules: List[Text] =
        List.from(all.map(_.rule).distinct.stdlib.sortBy { rule => -frequency(rule) })

      // The findings in the rules' order, so that the table and the chart both lead with
      // the rule that fired most, as the navigation does.
      val ordered: List[Report.Finding] =
        rules.bind[List[Report.Finding], Report.Finding, List[Report.Finding]]: (rule: Text) =>
          all.filter(_.rule == rule)

      val chart: List[Block] =
        if rules.nil then Nil else
          val series: List[Block.Series] =
            rules.map: (rule: Text) =>
              val hits = all.filter(_.rule == rule)
              val tone = if hits.exists(_.error) then Tone.Failure else Tone.Warning
              Block.Series(Inline.text(Report.named(rule)), List(hits.size.toDouble), tone)

          List(Block.Chart(Block.Chart.Kind.Bars, series))

      Report.summary(ordered, last.outcome.files, locale) :: chart

    val measured: List[Block] = selected.lay(Nil: List[Block]): (target: Target) =>
      val records: List[Census.Record] =
        census.lay(Nil: List[Census.Record]): (entry: (Target, Long, List[Census.Record])) =>
          if entry(0) == target then entry(2) else Nil

      Block.Heading(3, Inline.text(Phrases.census())) :: censusBlocks(target, records)

    (report + measured).to[Sequence]

  // The census, oldest first, as a sparkline per indicator and a table of every measurement,
  // newest first.
  private def censusBlocks(target: Target, records: List[Census.Record]): List[Block] =
    if records.nil then
      val absent = Inline.text(Phrases.noCensusBefore(target.profile)())

      List
        ( Block.Paragraph
            ( List
                ( Inline.Toned(Tone.Muted, absent),
                  Inline.Reference(t"flare metrics"),
                  Inline.Toned(Tone.Muted, Inline.text(Phrases.noCensusAfter())) ) ) )
    else
      val named: List[Text] = records.bind[List[Text], Text, List[Text]](_.totals.map(_(0)))
      val indicators: List[Text] = List.from(named.distinct.stdlib.sortBy(_.s))

      def total(record: Census.Record, indicator: Text): Int =
        record.totals.seek(_(0) == indicator).lay(0)(_(1))

      val series: List[Block.Series] =
        indicators.map: (indicator: Text) =>
          val values = records.map: (record: Census.Record) => total(record, indicator).toDouble
          Block.Series(Inline.text(indicator), values)

      val chart: Block = Block.Chart(Block.Chart.Kind.Sparkline, series)

      val headings: List[Block.Column] =
        List
          ( Block.Column(Inline.text(Phrases.commit())),
            Block.Column(Inline.text(Phrases.committed())) )

      val measures: List[Block.Column] =
        indicators.map: (indicator: Text) =>
          Block.Column(Inline.text(indicator), Block.Alignment.End, numeric = true)

      val columns: List[Block.Column] = headings + measures

      val newestFirst: List[Census.Record] = List.from(records.stdlib.reverse)

      val rows: List[Block.Row] =
        newestFirst.map: (record: Census.Record) =>
          val commit = Block.Cell(List(Inline.Reference(record.commit.keep(7))))
          val date = Block.Cell(Inline.text(dated(record.time*1000L)))

          val counts =
            indicators.map: (indicator: Text) =>
              Block.Cell(List(Inline.Numeral(total(record, indicator).toDouble, 0)))

          Block.Row(List(commit, date) + counts)

      val caption: List[Inline] = Inline.text(Phrases.measurements(records.size)())

      List(chart, Block.Table(columns, rows, caption))
