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
import pyrocosm.{Attend, Board, Boards, Inline, Job, Jobs, Names, Status as Gauge}

// `flare.Frontend`, qualified throughout: the `soundness.*` wildcard exports scintillate's
// `Frontend` too, now that the web front-end is on the classpath.

// One check, as the command line and the dashboard both run it: the compiler over a profile's
// files, then the linter over each unit, every finding handed to a sink as it is found, under a
// gauge of files parsed and then checked. The sink decides where it all goes — a terminal
// board, or the dashboard's cells — and can call the check off.
object Checking:
  // Whose the name of a check is, as Pyrocosm records who holds each name.
  val tool: Text = t"flare"

  // A check under a name of its own, as `brave-otter`, which Pyrocosm issues as it begins
  // (`Names`), so that nothing else on the machine, of Flare's or another tool's, is called
  // the same while it runs. Flare keeps no list of the checks it has run: a check is shown
  // only while it is under way, as a job, on a board and in the dashboard, so its name is
  // given back when it ends, however it ends. `names` is the machine's, but in a test.
  def named[result](names: Names = Names.shared)(check: Text => result): result =
    val name: Text = names.issue(tool)
    try check(name) finally names.release(name)

  // What a check is called wherever one line says it: its name, then the profile it is of.
  def title(name: Text, profile: Text): Text = t"$name · $profile"

  // A check as a job of the daemon, running from now: what its other commands, its dashboard
  // and the other tools of the swarm show while it runs, and may call off. It is titled with
  // the check's `name`. `invoker` is the word for who asked for it, and `called` is set when
  // it is called off, which the check's sink is to notice.
  def begin(name: Text, profile: Text, invoker: Text, called: Atomic[Boolean]): Job =
    Jobs.shared.begin(Inline.text(t"$name · check $profile"), invoker)(() => called() = true)

  // Carries a check out as its job, which is ended however the check ends: called off,
  // failed if anything it found is an error or it could not be finished, and succeeded
  // otherwise.
  def carry(job: Job, sink: Sink)(check: => Outcome): Outcome =
    var ended: Job.Outcome = Job.Outcome.Failed

    try
      val outcome: Outcome = check

      ended =
        if sink.aborted then Job.Outcome.Cancelled
        else if outcome.errors then Job.Outcome.Failed
        else Job.Outcome.Succeeded

      outcome

    finally Jobs.shared.finish(job.id, ended)

  object Sink:
    // A command's: each finding goes to its reporter as an excerpt, as it is found, which
    // scrolls it into the board beneath the gauge, or prints it at once where there is no
    // board. The check is called off by an interrupt, by leaving the board, or as the job it
    // is; how far it has got is the job's to say as well as the board's.
    def apply
      ( board:    Optional[Board],
        reporter: Boards.Reporter,
        watch:    Attend.Watch,
        root:     Text,
        job:      Job,
        called:   Atomic[Boolean] )
    :   Sink =

      new Sink:
        def aborted: Boolean = called() || watch.interrupted || board.lay(false)(_.aborted)

        def gauge(status: Gauge, caption: Text): Unit =
          Jobs.shared.progress(job.id, status, Inline.text(caption))
          board.let(_.gauge(status, caption))

        def found(finding: Report.Finding, text: Text): Unit =
          reporter.report(Report.excerpt(root, finding, text))

  trait Sink:
    def aborted: Boolean
    def gauge(status: Gauge, caption: Text): Unit
    def found(finding: Report.Finding, text: Text): Unit

  // What a check found: the compiler's result over `files` and the linter's findings.
  case class Outcome(files: Int, result: flare.Frontend.Result, findings: List[Report.Finding]):
    def texts: Map[Text, Text] =
      Map.from(result.units.map { (unit: flare.Frontend.Parsed) => (unit.path, unit.text) }.stdlib)

    def parseErrors: List[flare.Frontend.Diagnostic] = result.diagnostics.filter(_.error)

    // Every finding, a parse error among them under the rule `parse`, with its code.
    def all: List[Report.Finding] =
      parseErrors.map(Report.unparsed(_)) + findings

    def errors: Boolean = !parseErrors.nil || findings.exists(_.error)

  def run(profile: Workspace.Profile, pluginConfig: Config, files: List[Text], sink: Sink)
  :   Outcome =

    val enabled = Rules.enabled(pluginConfig)
    val features = profile.languages.map(_.s).stdlib
    val parsed: Atomic[Int] = Atomic(0)
    val checked: Atomic[Int] = Atomic(0)

    val result =
      flare.Frontend.run(files, profile.languages, Rules.lastPhase(enabled).tt): (phase: String) =>
        if phase == "parser" then
          sink.gauge
            ( Gauge.Reckoning(parsed.since(_ + 1).toLong, files.size.toLong), t"Parsing" )

    // A source which did not parse is found before any which did is checked, and is a finding
    // as the rest are, so that the sink has every finding of the check, in the outcome's order.
    result.diagnostics.filter(_.error).each: (diagnostic: flare.Frontend.Diagnostic) =>
      val text: Text = result.units.seek(_.path == diagnostic.path).lay(t"")(_.text)

      sink.found(Report.unparsed(diagnostic), text)

    def check(unit: flare.Frontend.Parsed): List[Report.Finding] =
      if sink.aborted then Nil else
        val report =
          Linter.check(pluginConfig, unit.path.s, unit.text.s, unit.tree, unit.source, features)

        val found: List[Report.Finding] =
          List.from:
            report.violations.map: (violation: Violation, severity: Linter.Severity) =>
              Report.Finding
                ( violation.file.tt,
                  violation.line,
                  violation.column,
                  violation.rule.tt,
                  violation.message.tt,
                  severity == Linter.Severity.Error,
                  Report.code(violation.rule.tt) )

        found.each: (finding: Report.Finding) => sink.found(finding, unit.text)

        val total = result.units.size.toLong
        sink.gauge(Gauge.Reckoning(checked.since(_ + 1).toLong, total), t"Checking")

        found

    val findings: List[Report.Finding] =
      result.units.bind[List[Report.Finding], Report.Finding, List[Report.Finding]](check)

    Outcome(files.size, result, findings)
