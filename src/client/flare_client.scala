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

import scala.caps

// `Report` here is Flare's own: the umbrella import leaves out probably's, which reaches the
// classpath through anthology.
import soundness.{Report as _, *}
import dysasymptotics.linearSize
import interpreters.posixInterpreter
import probates.cancelProbate
import pyrocosm.standardRendering.given
import pyrocosm.{Attend, Block, Board, Boards, Inline, Manner, Status as Gauge}
import pyrocosm.{TerminalRenderer, Tool}
import pyrocosm.{ambient, operands, strays, words}
import threads.platformThreads

// The exit statuses flare can terminate with, declared as objects (a `Status` must be an
// `object`, not a `val` — soundness#1811) so that the precise union of an `execute` block's
// result type documents them: `Status.Admissible` reifies the union, and the manpage's EXIT
// STATUS section is generated from it.
// The statuses every tool shares are Pyrocosm's, and are used here by its names: `Tool.Failed`
// (1) where error-severity violations were reported, `Tool.Missing` (3) where there is no
// `.pyrocosm/flare/config.tel`, `Tool.Misconfigured` (17) where the configuration could not be
// used, with `Tool.UsageError` (2) and `Tool.NoCredential` (16). Flare's own are numbered from
// 32, in the order they are declared, so that none collides with those; the suite checks it.
object ParseFailure extends Status(32, t"a source file could not be parsed")
object NoRepository extends Status(33, t"the project is not in a git repository")
object NotesFailed extends Status(34, t"the git notes could not be written or read")
object ModelFailed extends Status(35, t"the model could not be consulted")
object AssessIncomplete extends Status(36, t"some candidates were not judged")

// Flare's user interface, in one namespace: its subcommands and flags. The object exists so each
// can carry its natural name without a package-level `val` shadowing a Soundness export of the
// same name for the whole `flare` package.
object ui:
  val Check = Subcommand("check", "check a profile's sources against its style and rules")

  val Metrics =
    Subcommand("metrics", "count a profile's rules and gates, and record the census in git notes")

  val Options =
    Subcommand
      ( "options", "print the -P:flare: options equivalent to a profile, for the compiler plugin" )

  val Rules = Subcommand("rules", "list the rules a profile checks")

  val Assess =
    Subcommand
      ( "assess",
        "have a model judge a profile's candidate definitions against an assessment rule, and " +
          "record the verdicts in git notes" )

  // Flare's own subcommands: what a profile may not be named, with Pyrocosm's, and what a
  // command line which names none of them is shown.
  val own: List[Subcommand] = List(Check, Metrics, Options, Rules, Assess)

  // How each command is written, as a usage error says it (`Tool#misuse`).
  object synopsis:
    val check: Text = t"flare [check] [--terse] [<profile>] [<path>...]"
    val options: Text = t"flare options [<profile>]"
    val rules: Text = t"flare rules [<profile>]"
    val metrics: Text = t"flare metrics [--force] [--dry-run] [--show <commit>] [<profile>]"

    val assess: Text =
      t"flare assess [--force] [--dry-run] [--show <commit>] [--limit <n>] [--report] " +
        t"[<rule>...] [<profile>]"

  val Force  = Flag[Unit]("force", false, List('f'), "overwrite an existing note")
  val DryRun = Flag[Unit]("dry-run", false, List('n'), "print the census without writing any note")

  val Show =
    Flag[Text]("show", false, List('s'), "print the census recorded for a commit or input tree")

  val Limit =
    Flag[Text]("limit", false, List('l'), "judge at most this many candidates, the likeliest first")

  val Report =
    Flag[Unit]
      ( "report", false, List('r'), "add per-criterion counts and band totals to the ranking" )

  // The port `flare serve` listens on; `--port`, the `flare.port` property, `FLARE_PORT` and
  // `port` in either config file all reach it — and `Tool` reads the same keyword for the
  // front-end a config's `serve` launches.

// Flare as a Pyrocosm tool: `about`, `install`, `quit` and `--version` come from `Tool`, as does
// the search for `.pyrocosm/flare/config.tel`, and the dashboard a config's `serve` launches.
// Capitalised, since a `val flare` would clash with the launcher's `@main def flare`.
val Flare: Tool =
  Tool
    ( t"flare",
      prose = t"Flare checks Scala 3 sources against Consequent Style and a project's own " +
        t"rules, defined in .pyrocosm/flare/config.tel, and records a census of those " +
        t"rules in git notes so that the counts can be followed commit by commit.",
      web   = flare.Dashboard.web )

// A failure as a command reports it before it exits, on standard error as every tool does,
// labelled with the `variant`th variant of `error` in `↯/f.23`: `flare: ↯/f.23.9 <message>`.
// Error 7 is retired, and its number is not used again: it was a command which named no
// profile where the configuration has several, or no rule where the profile assesses none,
// and both are a command line which was not understood, Pyrocosm's `↯/f.14.1` (`misuse`).
private def failure(error: Int, variant: Int = 0)(message: Text)(using Stdio): Unit =
  Flare.complain(pyrocosm.Bolts(FlareBolts.client, error, variant), message)

// The words on the command line which are neither options nor the values of options, as
// Pyrocosm's `operands` tells them apart: `--show` and `--limit` are the options which take a
// value, so the word after one is not a profile, a rule or a path.
private def named(arguments: List[Argument]): List[Text] =
  arguments.operands(List(ui.Show, ui.Limit)).words

// The options on the command line which the command does not take, given those it does: an
// option nothing reads would otherwise be dropped without a word. The settings of the daemon's
// services may stand on any command line.
private def stray(arguments: List[Argument], accepted: List[Flag | Setting]): List[Text] =
  arguments.strays(accepted + Flare.serviceSettings)

// Whether a command line with no subcommand begins with a word flare cannot place: neither a
// profile of the configuration, nor a path which exists. Such a word is taken for a subcommand
// flare does not have, and answered with its usage, whether or not there is a configuration:
// that is asked for only once the command line has been understood.
private def unplaced(workspace: Workspace.Outcome, directory: Text, words: List[Text]): Boolean =
  words.head.lay(false): (word: Text) =>
    val profile: Boolean = workspace match
      case Workspace.Outcome.Loaded(config) => config.profile(word).present
      case _                                => false

    !profile && !Sources.existent(Sources.resolve(directory, word))

// Which profile the words name, and which paths: the first word is a profile if the configuration
// defines one of that name; otherwise every word is a path. With one profile it needs no naming;
// with several, an unnamed profile is a usage error, and the third element says why, for the
// command to add to its synopsis.
private def select(config: Workspace.Config, words: List[Text])
:   (Optional[Workspace.Profile], List[Text], Optional[Text]) =

  words match
    case head :: tail if config.profile(head).present => (config.profile(head), tail, Unset)
    case _ if config.profiles.size == 1               => (config.profiles.head, words, Unset)

    case _ =>
      val names = config.profiles.map(_.name).join(t", ")
      (Unset, words, t"the configuration defines several profiles ($names), so one must be named")

// A command which could not tell which profile was meant, as a misuse of it: the command's
// synopsis, and why it was not enough.
private def unselected(synopsis: Text, reason: Text)(using Stdio): Tool.UsageError.type =
  Flare.misuse(t"$synopsis; $reason")

// The client's command dispatch. The `@main` entry point and burdock's `externalize` wrapper live
// alone in the `launcher` module (`src/launcher/flare_launcher.scala`), which depends on this
// module (and `plugin`) as PUBLISHED artifacts — so `externalize` records their jar hashes and the
// repackager turns them into on-demand `Burdock-Require` downloads instead of inlining them.
//
// The standard subcommands (`about`, `install`, `quit`) and `--version` are handled first, by
// `Tool.standard`; only a present `--version` is consumed, so `flare --terse` and a bare `flare`
// still reach the catch-all check. The `Configurator` it provides goes unused: flare reads its
// configuration through `Workspace`, not through `Setting`s.
// An object rather than a top-level method, so that it can declare its use of the global
// `threads` the completions executive supervises under and the `Watcher` the daemon watches its
// state files with: a top-level definition can carry no `uses` clause.
object Client uses parasite.threads, surveillance.Watcher:
  def run(): Unit =
    // A failure which escapes a command is reported by Pyrocosm's backstop, as `↯/f.14.11` on
    // standard error, and ends the invocation with `Tool.Crashed`.
    given Backstop = Flare.backstop

    // The completions executive supervises under the global `threads`, a capability it declares
    // it uses; `cli` takes a pure executive, so it is vouched pure here, as the invocation's
    // capabilities are in `ambient`.
    given executive: exoskeleton.executives.CompletionsExecutive =
      caps.unsafe.unsafeAssumePure(executives.completionsExecutive)

    // The dispatch is vouched pure, as the executive is: it uses the invocation's capabilities,
    // which `standard` is given beside it, and the separation checker takes the two for one
    // capability held twice.
    cli:
      val work: Configurator -> Execution =
        caps.unsafe.unsafeAssumePure: (configurator: Configurator) =>
          given Configurator = configurator
          dispatch()

      Flare.standard(work(summon[Configurator]))

// The dispatch is a method rather than the body of the `cli` block: that block runs on a
// connection's task and may retain only what is durable, a rule the inline body's closures (a
// `safely`, the served dashboard's task) fail under, where a method's are typed on their own.
private def dispatch()
  ( using Cli, Resident, Monitor, Environment, Interpreter, Configurator )
:   Execution =

  val directory: Text = summon[Cli].workingDirectory.directory()
  val workspace: Workspace.Outcome = Workspace.load(directory)

  // The dashboard offers the profiles of every project the daemon has seen. And a profile is
  // named by a word of the command line, so each word which is neither an option nor the
  // value of one is offered the configuration's profiles where it is being completed, beside
  // whatever else may stand there: a subcommand, which adds itself as it is matched below.
  workspace match
    case Workspace.Outcome.Loaded(config) =>
      flare.Dashboard.register(config)

      val profiles: List[Suggestion] = config.profiles.map: (profile: Workspace.Profile) =>
        Suggestion(profile.name, t"a profile of this project", operand = true)

      arguments.operands(List(ui.Show, ui.Limit)).each: (argument: Argument) =>
        argument.suggest(profiles + prior)

    case _ =>
      ()

  // Each arm refuses the options its command does not take before anything else, and the
  // configuration is asked for only by a command which has been understood: outside a project,
  // a misspelt subcommand or option is a usage error, and not a missing configuration.
  arguments match
    case ui.Options() :: rest =>
      val unknown: List[Text] = stray(rest, Nil)

      if unknown.nil then ambient(options(workspace, named(rest)))
      else ambient(Flare.misuse(ui.synopsis.options, unknown))

    case ui.Rules() :: rest =>
      val unknown: List[Text] = stray(rest, Nil)

      if unknown.nil then ambient(rules(workspace, named(rest)))
      else ambient(Flare.misuse(ui.synopsis.rules, unknown))

    case ui.Metrics() :: rest =>
      val force  = ui.Force().present
      val dryRun = ui.DryRun().present
      val show   = ui.Show().value
      val unknown: List[Text] = stray(rest, List(ui.Force, ui.DryRun, ui.Show))

      if unknown.nil then ambient(metrics(workspace, named(rest), force, dryRun, show))
      else ambient(Flare.misuse(ui.synopsis.metrics, unknown))

    case ui.Assess() :: rest =>
      val force  = ui.Force().present
      val dryRun = ui.DryRun().present
      val show   = ui.Show().value
      val limit  = ui.Limit().value
      val report = ui.Report().present

      val unknown: List[Text] =
        stray(rest, List(ui.Force, ui.DryRun, ui.Show, ui.Limit, ui.Report))

      if !unknown.nil then ambient(Flare.misuse(ui.synopsis.assess, unknown)) else
        ambient(assess(workspace, directory, named(rest), force, dryRun, show, limit, report))

    case ui.Check() :: rest =>
      val terse: Boolean = Tool.terse
      val unknown: List[Text] = stray(rest, List(Tool.ui.Terse))

      if unknown.nil then ambient(check(workspace, directory, named(rest), terse))
      else ambient(Flare.misuse(ui.synopsis.check, unknown))

    // `flare`, `flare <profile>`, `flare <path>…` and `flare --terse`: a check. A leading option
    // is the check's, and a first word which is neither a profile nor a path is a subcommand
    // flare does not have.
    case rest =>
      val terse: Boolean = Tool.terse
      val unknown: List[Text] = stray(rest, List(Tool.ui.Terse))
      val words: List[Text] = named(rest)

      if !unknown.nil then ambient(Flare.misuse(ui.synopsis.check, unknown))
      else if unplaced(workspace, directory, words) then ambient(Flare.usage(ui.own))
      else ambient(check(workspace, directory, words, terse))

// The configuration, or the status to exit with when there is none to use.
private def loaded(workspace: Workspace.Outcome)(using Stdio)
:   Workspace.Config | Tool.Missing.type | Tool.Misconfigured.type =

  workspace match
    case Workspace.Outcome.Loaded(config) => config

    case Workspace.Outcome.Missing =>
      failure(1, 1)(t"no .pyrocosm/flare/config.tel was found here or above")
      Tool.Missing

    // Each error is labelled with its own code, under the file it is an error of.
    case Workspace.Outcome.Invalid(faults) =>
      faults.each: (fault: Workspace.Fault) =>
        Err.println(t"flare: ${fault.file} could not be used:")
        fault.errors.each: (error: Text) => Err.println(t"  $error")

      Tool.Misconfigured

// The word for who ran the command, as a job says who asked for it.
private def invoker(using Environment): Text = pyrocosm.Invoker.detect match
  case pyrocosm.Invoker.Human         => t"human"
  case pyrocosm.Invoker.Claude        => t"claude"
  case pyrocosm.Invoker.Codex         => t"codex"
  case pyrocosm.Invoker.GithubActions => t"github-actions"

// What a check can end with, once it has a profile to check.
private type Checked = Exit | Tool.Failed.type | ParseFailure.type | Tool.Aborted.type

private def check
  ( workspace: Workspace.Outcome, directory: Text, words: List[Text], terse: Boolean )
  ( using Cli, Stdio, Console, Environment, WorkingDirectory, Monitor, Resident )
:   Exit | Tool.Failed.type | Tool.UsageError.type | Tool.Missing.type | Tool.Misconfigured.type |
  ParseFailure.type | Tool.Aborted.type =

  loaded(workspace) match
    case Tool.Missing       => Tool.Missing
    case Tool.Misconfigured => Tool.Misconfigured

    case config: Workspace.Config => select(config, words) match
      case (_, _, reason: Text) =>
        unselected(ui.synopsis.check, reason)

      case (profile: Workspace.Profile, paths, _) =>
        val plugin = config.pluginConfig(profile)
        val pluginConfig = plugin.config

        if !plugin.errors.nil then
          Err.println(t"flare: profile `${profile.name}` could not be used:")
          plugin.errors.each: (error: Text) => Err.println(t"  $error")
          Tool.Misconfigured
        else
          val restrict: List[Text] = paths.map: (path: Text) => Sources.resolve(directory, path)
          val files = safely(Sources.expand(config.root, profile, restrict)).or(Nil)

          // How the report is printed is Pyrocosm's to say (`Manner`): rich for a reader at a
          // terminal; a line for each finding where the output is piped, an agent reads it or
          // `--terse` asked; and with a workflow's annotations besides, in GitHub Actions.
          val manner: Manner = Manner.detect(terse)

          val renderer: TerminalRenderer = TerminalRenderer()

          // The board is a rich report's, on a screen: findings scroll into its content panel
          // as each file is checked, under a gauge of files parsed and then checked, and are
          // printed once it has closed. Where there is none, each finding is printed as it
          // is found, in the report's manner.
          // The check is a job of the daemon, so that it is seen, and can be called off,
          // from wherever the daemon's jobs are shown; the board's gauge is that job's.
          // The check has a name, Pyrocosm's to issue, for as long as it is under way: the
          // job is titled with it, the board is, and the summary begins with it.
          val called: Atomic[Boolean] = Atomic(false)

          Checking.named(): (name: Text) =>
            val job: pyrocosm.Job = Checking.begin(name, profile.name, invoker, called)
            val title: Text = t"flare: ${Checking.title(name, profile.name)}"
            val board: Optional[Board] = Boards.board(title, manner, job.id)
            val reporter: Boards.Reporter = Boards.reporter(board, Flare.columns, manner)

            // An interrupt, or leaving the board, calls the check off: the files not yet
            // checked are left, and the command ends as one which was interrupted does.
            Attend.aborting[Checked](board): (watch: Attend.Watch) =>
              val sink: Checking.Sink =
                Checking.Sink(board, reporter, watch, config.root, job, called)

              val outcome: Checking.Outcome =
                Checking.carry(job, sink):
                  Boards.showing(board)(Checking.run(profile, pluginConfig, files, sink))

              // Each finding is a diagnostic, and so is printed on standard error; the table
              // of the rules which fired is the check's result, on standard output. A check
              // which was called off has no result, and says so after what it had found.
              val found: List[Block] = if reporter.streamed then Nil else reporter.problems

              if sink.aborted then
                Flare.report(found, manner, renderer)
                Err.println(t"flare: the check $name was abandoned")
              else
                val summary: Block = Report.summary(outcome.all, files.size, name = name)
                Flare.report(found + List(summary), manner, renderer)

              if !outcome.parseErrors.nil then ParseFailure
              else if outcome.findings.exists(_.error) then Tool.Failed
              else Exit.Ok

      case _ =>
        Tool.UsageError

private def options(workspace: Workspace.Outcome, words: List[Text])(using Stdio)
:   Exit | Tool.UsageError.type | Tool.Missing.type | Tool.Misconfigured.type =

  loaded(workspace) match
    case Tool.Missing       => Tool.Missing
    case Tool.Misconfigured => Tool.Misconfigured

    case config: Workspace.Config => select(config, words) match
      case (profile: Workspace.Profile, _, _) =>
        config.pluginOptions(profile).each: (option: Text) => Out.println(t"-P:flare:$option")
        Exit.Ok

      case (_, _, reason: Text) =>
        unselected(ui.synopsis.options, reason)

      case _ => Tool.UsageError

private def rules(workspace: Workspace.Outcome, words: List[Text])(using Stdio)
:   Exit | Tool.UsageError.type | Tool.Missing.type | Tool.Misconfigured.type =

  loaded(workspace) match
    case Tool.Missing       => Tool.Missing
    case Tool.Misconfigured => Tool.Misconfigured

    case config: Workspace.Config => select(config, words) match
      case (profile: Workspace.Profile, _, _) =>
        val pluginConfig = config.pluginConfig(profile).config

        // A rule of the style by its code, `↯/c.1.4`, as it is reported.
        List.from(Rules.style).each: (rule: flare.Rule) =>
          val state =
            if pluginConfig.omits(rule.id) then t"omitted"
            else if pluginConfig.strictly(rule.id) || pluginConfig.errors then t"error"
            else t"warn"

          val code = t"↯/${rule.id.tt}"
          Out.println(t"$code\t${rule.principle.toString.tt}\t${rule.phase.tt}\t$state")

        config.rules.each: (rule: Workspace.Rule) =>
          val enforcement = profile.enforced.filter(_.rule == rule.name).head

          val state = enforcement.lay(t"measured"): (e: Workspace.Enforcement) =>
            e.severity.or(rule.severity).or(t"warn")

          val predicates =
            rule.predicates.map { (p: Workspace.Predicate) => t"${p.kind} ${p.target}" }.join(t"; ")

          Out.println(t"${rule.name}\tProject\tparser\t$state\t$predicates")

        Exit.Ok

      case (_, _, reason: Text) =>
        unselected(ui.synopsis.rules, reason)

      case _ => Tool.UsageError

private def metrics
  ( workspace: Workspace.Outcome, words: List[Text], force: Boolean, dryRun: Boolean,
    show: Optional[Text] )
  ( using Stdio, Console, Environment, WorkingDirectory, Monitor, Resident )
:   Exit | Tool.UsageError.type | Tool.Missing.type | Tool.Misconfigured.type | ParseFailure.type |
  NoRepository.type | NotesFailed.type =

  loaded(workspace) match
    case Tool.Missing       => Tool.Missing
    case Tool.Misconfigured => Tool.Misconfigured

    case config: Workspace.Config => select(config, words) match
      case (_, _, reason: Text) =>
        unselected(ui.synopsis.metrics, reason)

      case (profile: Workspace.Profile, _, _) =>
        val namespace = profile.notes.or(t"flare")

        Repository.locate(config.root) match
          case repository: Repository => show match
            case target: Text => showCensus(repository, namespace, profile.name, target)
            case _            => measure(config, profile, repository, namespace, force, dryRun)

          case _ =>
            val root = config.root
            failure(9)(t"$root is not inside a git repository, so nothing can be recorded")
            NoRepository

      case _ => Tool.UsageError

private def showCensus(repository: Repository, namespace: Text, profile: Text, target: Text)
  ( using Stdio, WorkingDirectory )
:   Exit | NotesFailed.type =

  repository.resolve(target) match
    case hash: Text =>
      given Census.Measurement is pyrocosm.Recordable = Census.recordable(namespace)

      // A commit has the tree measured for this profile bound to it; a tree is its own key.
      val census: Optional[Census.Measurement] =
        if repository.objectType(hash) == t"commit"
        then Census.recorded(repository, namespace, profile, hash)
        else repository.read[Census.Measurement](namespace, hash)

      census match
        case measurement: Census.Measurement =>
          Out.print(Census.body(measurement))
          Exit.Ok

        case _ =>
          failure(10, 1)
            ( t"no census is recorded for `$target` (profile `$profile`) under " +
              Repository.ref(namespace) )

          NotesFailed

    case _ =>
      failure(10, 2)(t"`$target` is not a commit or tree in this repository")
      NotesFailed

private def measure
  ( config: Workspace.Config, profile: Workspace.Profile, repository: Repository, namespace: Text,
    force: Boolean, dryRun: Boolean )
  ( using Stdio, Console, Environment, WorkingDirectory, Monitor, Resident )
:   Exit | Tool.Misconfigured.type | ParseFailure.type | NotesFailed.type =

  val plugin = config.pluginConfig(profile, census = true)
  val pluginConfig = plugin.config

  if !plugin.errors.nil then
    Err.println(t"flare: profile `${profile.name}` could not be used:")
    plugin.errors.each: (error: Text) => Err.println(t"  $error")
    Tool.Misconfigured
  else
    val files = safely(Sources.expand(config.root, profile, Nil)).or(Nil)
    val features = profile.languages.map(_.s).stdlib

    // The board is a rich report's, on a screen; where there is none the count goes unshown
    // until its table is printed.
    val manner: Manner = Manner.detect()
    val board: Optional[Board] = Boards.board(t"flare metrics: ${profile.name}", manner)

    def work(): (flare.Frontend.Result, List[(Text, List[(Text, Int)])]) =
      val parsed: Atomic[Int] = Atomic(0)
      val counted: Atomic[Int] = Atomic(0)

      val result =
        flare.Frontend.run(files, profile.languages, t"parser"): (phase: String) =>
          if phase == "parser" then
            val progress = Gauge.Reckoning(parsed.since(_ + 1).toLong, files.size.toLong)
            board.let(_.gauge(progress, t"Parsing"))

      val perFile: List[(Text, List[(Text, Int)])] =
        result.units.map: (unit: flare.Frontend.Parsed) =>
          val report =
            Linter.check(pluginConfig, unit.path.s, unit.text.s, unit.tree, unit.source, features)

          val progress = Gauge.Reckoning(counted.since(_ + 1).toLong, result.units.size.toLong)
          board.let(_.gauge(progress, t"Counting"))

          val relative =
            if unit.path.starts(t"${config.root}/") then unit.path.skip(config.root.length + 1)
            else unit.path

          val counts: List[(Text, Int)] =
            List.from:
              report.census.map: (indicator: String, count: Int) => (Text(indicator), count)

          if !counts.nil then
            val listed = counts.map { (i: Text, n: Int) => t"$i $n" }.join(t", ")
            board.let(_.append(Block.Paragraph(Inline.text(t"$relative: $listed"))))

          (relative, counts)

      (result, perFile)

    val (result, perFile) = Boards.showing(board)(work())

    val totals = Census.totals(perFile)

    if result.diagnostics.exists(_.error) then
      val unparsed: List[flare.Frontend.Diagnostic] = result.diagnostics.filter(_.error)
      Flare.report(Report.unparsed(config.root, unparsed), manner, TerminalRenderer())
      failure(8)(t"a source did not parse, so nothing was recorded")
      ParseFailure
    else
      repository.inputTree(files) match
        case tree: Text =>
          Flare.report(List(Report.census(totals, files.size, tree)), manner, TerminalRenderer())

          if dryRun then Exit.Ok else
            val head = repository.head()

            val measurement =
              Census.Measurement
                ( profile.name, tree, head.or(t""), repository.dirty(),
                  Census.moment(), Flare.version, files.size, totals,
                  perFile.filter(!_(1).nil) )

            given Census.Measurement is pyrocosm.Recordable = Census.recordable(namespace)
            val existing = repository.read[Census.Measurement](namespace, tree)

            // The tree note is written once per distinct input tree: the same inputs give the
            // same census, so a second run only binds the tree to a new commit.
            val treeOutcome: Optional[Boolean] =
              if existing.present && !force then Unset else repository.write(tree, measurement)

            val pointerOutcome: Optional[Boolean] = head match
              case commit: Text =>
                if repository.bound(commit).has(tree) then Unset else repository.bind(commit, tree)

              case _ =>
                Err.println
                  ( t"flare: the repository has no HEAD commit, so the census is bound to none" )

                Unset

            if treeOutcome == false || pointerOutcome == false then
              failure(10, 3)(t"the git notes could not be written")
              NotesFailed
            else
              flare.Dashboard.measured()
              val where = Repository.ref(namespace)
              val commit = head.lay(t""): (c: Text) => t", commit $c"

              (treeOutcome, pointerOutcome) match
                case (Unset, Unset) =>
                  Err.println
                    ( t"flare: already recorded under $where (tree $tree$commit); use --force " +
                      t"to replace the census" )

                case (Unset, _) =>
                  Err.println
                    ( t"flare: census for tree $tree already recorded under $where; bound it " +
                      t"to commit ${head.or(t"")}" )

                case _ =>
                  Err.println(t"flare: recorded under $where (tree $tree$commit)")

              Exit.Ok

        case _ =>
          failure(10, 4)(t"the input tree could not be written; is `git` on the PATH?")
          NotesFailed

// `flare assess [<rule>…] [<profile>]`: the rules named, or every rule the profile lists under
// `assess`; each run in turn, its ranking printed worst first and recorded in git notes.
private def assess
  ( workspace: Workspace.Outcome, directory: Text, words: List[Text], force: Boolean,
    dryRun: Boolean, show: Optional[Text], limit: Optional[Text], report: Boolean )
  ( using Stdio, Console, Environment, WorkingDirectory, Resident )
:   Exit | Tool.UsageError.type | Tool.Missing.type | Tool.Misconfigured.type | ParseFailure.type |
  NoRepository.type | NotesFailed.type | Tool.NoCredential.type | ModelFailed.type |
  AssessIncomplete.type =

  loaded(workspace) match
    case Tool.Missing       => Tool.Missing
    case Tool.Misconfigured => Tool.Misconfigured

    case config: Workspace.Config =>
      val named: List[Text] = words.filter: (w: Text) => config.assessment(w).present
      val others: List[Text] = words.filter: (w: Text) => config.assessment(w).absent

      select(config, others) match
        case (_, _, reason: Text) =>
          unselected(ui.synopsis.assess, reason)

        case (profile: Workspace.Profile, _, _) =>
          val chosen: List[Text] = if named.nil then profile.assessed else named

          val rules: List[Workspace.Assessment] =
            chosen
            . bind[List[Workspace.Assessment], Workspace.Assessment, List[Workspace.Assessment]]:
                (name: Text) =>
                  config.assessment(name).lay(Nil: List[Workspace.Assessment])(List(_))

          if rules.nil then
            unselected
              ( ui.synopsis.assess,
                t"profile `${profile.name}` assesses nothing, so a rule must be named, or " +
                  t"`assess <rule>` added to the profile" )
          else
            Repository.locate(config.root) match
              case repository: Repository =>
                val statuses: List[Assessed] =
                  rules.map: (rule: Workspace.Assessment) =>
                    show match
                      case target: Text => showAssessment(repository, rule, target)

                      case _ =>
                        assessOne
                          ( config, profile, rule, repository, directory, force, dryRun, limit,
                            report )

                statuses.filter(_ != Exit.Ok).head.or(Exit.Ok)

              case _ =>
                failure(9)
                  ( t"${config.root} is not inside a git repository, so nothing can be " +
                    t"recorded" )

                NoRepository

        case _ => Tool.UsageError

private def showAssessment(repository: Repository, rule: Workspace.Assessment, target: Text)
  ( using Stdio, WorkingDirectory )
:   Exit | NotesFailed.type =

  repository.resolve(target) match
    case hash: Text =>
      val recorded: Optional[Verdicts.Assessment] =
        if repository.objectType(hash) == t"commit"
        then Recording.recorded(repository, rule.name, hash)
        else Recording.assessment(repository, rule.name, hash)

      recorded match
        case assessment: Verdicts.Assessment =>
          Out.println(Assessing.heading(assessment))
          assessment.ranked.each: (r: Verdicts.Ranked) => Out.println(Assessing.line(r))
          Exit.Ok

        case _ =>
          val namespace = Recording.namespace(rule.name)

          failure(10, 5)
            ( t"no assessment for rule `${rule.name}` is recorded for `$target` under " +
              Repository.ref(namespace) )

          NotesFailed

    case _ =>
      failure(10, 2)(t"`$target` is not a commit or tree in this repository")
      NotesFailed

// What assessing one rule can end with.
private type Assessed =
  Exit | Tool.Misconfigured.type | ParseFailure.type | NotesFailed.type | Tool.NoCredential.type |
    ModelFailed.type | AssessIncomplete.type

private def assessOne
  ( config: Workspace.Config, profile: Workspace.Profile, rule: Workspace.Assessment,
    repository: Repository, directory: Text, force: Boolean, dryRun: Boolean,
    limit: Optional[Text], report: Boolean )
  ( using Stdio, Environment, WorkingDirectory, Resident )
:   Assessed =

  config.model(rule.model) match
    case model: Workspace.Model =>
      Rubric.load(config.root, rule.rubric) match
        case rubric: Rubric =>
          // A dry run consults no model, so it needs no credential.
          val key: Optional[Text] =
            if dryRun then t"" else Flare.credential(model.credential, directory)

          key match
            case key: Text =>
              val files = safely(Sources.expand(config.root, profile, Nil)).or(Nil)
              val criteria: List[Text] = rule.criteria.map(_.id)

              val oracle: (Text -> Text) => Oracle.Oracle =
                (digests: Text -> Text) =>
                  Oracle.Anthropic(model, key, rubric, criteria, digests, 30)

              val outcome =
                Assessing.run
                  ( config, profile, rule, model, rubric, repository, files, oracle,
                    limit.let { (n: Text) => safely(n.as[Int]) }, force, dryRun,
                    (message: Text) => Err.println(t"flare: $message") )

              if !outcome.parseErrors.nil then
                Flare.report(Report.unparsed(config.root, outcome.parseErrors))
                failure(8)(t"a source did not parse, so nothing was recorded")
                ParseFailure
              else
                if dryRun && outcome.scored.nil then
                  outcome.candidates.each: (candidate, digest) =>
                    Out.println(Assessing.line(candidate, digest))

                outcome.scored.each: (s: Assessing.Scored) => Out.println(Assessing.line(s))

                if report then
                  Assessing.bandLines(outcome.assessment).each(Out.println(_))
                  Assessing.criterionLines(rule, outcome.scored).each(Out.println(_))

                Out.println(Assessing.summary(rule, outcome, rubric))

                outcome.recorded match
                  case false =>
                    failure(10, 3)(t"the git notes could not be written")
                    NotesFailed

                  case _ =>
                    if !dryRun && outcome.unjudged > 0 then AssessIncomplete else Exit.Ok

            case _ =>
              failure(11, 3)
                ( t"no credential `${model.credential}` could be found; declare it in " +
                  t"~/.config/pyrocosm/credentials.tel or set the conventional environment " +
                  t"variable" )

              Tool.NoCredential

        case _ =>
          failure(11, 2)(t"the rubric `${rule.rubric}` for rule `${rule.name}` could not be read")

          Tool.Misconfigured

    case _ =>
      failure(11, 1)(t"rule `${rule.name}` names model `${rule.model}`, which is not defined")
      Tool.Misconfigured
