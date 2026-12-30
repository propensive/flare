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

// Pyrocosm's `Language`, `Token`, `Status` and friends shadow Soundness exports of the same
// names, so the umbrella import leaves those out and the model's own names are used directly.
import soundness.{Language as _, *}
import dysasymptotics.linearSize
import pyrocosm.Filing
import pyrocosm.{Block, Inline, Language, Tone, Tongue, modelLines}

// What a check found, rendered once: a paragraph and a highlighted excerpt per violation, then a
// table of the rules that fired, in Pyrocosm's semantic model. How they are printed is
// Pyrocosm's (`Tool#report`): drawn for a terminal, or one grep-able line per finding for a
// log, a pipe or an agent, and on request.
object Report:
  // A finding's `rule` is a rule of the style's code without the `↯/`, `c.2.2.1`, or a project
  // rule's name, or `parse` for a source which did not parse; `code` is what it is reported
  // under (see `code`).
  case class Finding
    ( path:    Text,
      line:    Int,
      column:  Int,
      rule:    Text,
      message: Text,
      error:   Boolean,
      code:    fulminate.Bolt ):

    // Is this a violation of a project rule, which is reported with the rule's name?
    def project: Boolean =
      code.subdivision == FlareBolts.plugin && code.error == FlareBolts.projectViolation

  // The code a violation of `rule` is reported under, as the plugin reports it: flare's violation
  // of a style rule carrying the rule's own code, `↯/f.21.1/c.2.2.1`, or its violation of a
  // project rule, `↯/f.21.2`.
  def code(rule: Text): fulminate.Bolt = fulminate.Bolt.parse(t"↯/${FlareBolts.reported(rule.s)}")

  // A rule as a table or a list names it: a rule of the style by its code, `↯/c.2.2.1`, and any
  // other by its name.
  def named(rule: Text): Text = if Rules.styled(rule.s) then t"↯/$rule" else rule

  // `path` relative to the project root, for the report; the full path is noise the reader
  // already knows.
  def relative(root: Text, path: Text): Text = Filing.relative(root, path)

  // Every finding as a diagnostic, each with its excerpt of the source it is in, where that
  // was read.
  def excerpts(root: Text, findings: List[Finding], texts: Map[Text, Text]): List[Block] =
    findings.map: (finding: Finding) => excerpt(root, finding, texts.at(finding.path).or(t""))

  // A source which did not parse, as a finding: under the rule `parse`, an error, with the
  // code the compiler's complaint is reported under.
  def unparsed(diagnostic: flare.Frontend.Diagnostic): Finding =
    Finding
      ( diagnostic.path, diagnostic.line, diagnostic.column, t"parse", diagnostic.message, true,
        diagnostic.bolt )

  // The sources which did not parse, as diagnostics, for a command which can do nothing with
  // the rest and reports these alone.
  def unparsed(root: Text, diagnostics: List[flare.Frontend.Diagnostic]): List[Block] =
    excerpts(root, diagnostics.map(unparsed(_)), Map())

  // The finding as a diagnostic: where, its code, what (after a project rule's name); and the
  // line it is on, a line of context either side, numbered as the file numbers them, with a
  // caret at the column.
  def excerpt(root: Text, finding: Finding, text: Text): Block =
    val tone  = if finding.error then Tone.Failure else Tone.Warning
    val style = if finding.error then Block.Note.Style.Erroneous else Block.Note.Style.Caution
    val location = Block.Location(relative(root, finding.path), finding.line, finding.column)

    val named: List[Inline] =
      if !finding.project then Nil
      else List(Inline.Toned(tone, Inline.text(t"${finding.rule}:")), Inline.Textual(t" "))

    val message: Block = Block.Paragraph(named + List(Inline.Textual(finding.message)))

    val lines: List[Text] = text.cut(t"\n")
    val first = (finding.line - 2).max(0)
    val last  = (finding.line + 1).min(lines.size)
    val shown: List[Text] = List.from(lines.stdlib.slice(first, last))

    val excerpt: List[Block] =
      if shown.nil then Nil else
        val focus  = finding.line - 1 - first
        val length = shown.stdlib.lift(focus).map(_.length).getOrElse(0)
        val column = (finding.column - 1).max(0).min(length)
        val note   = Block.Note(focus, column, column, style)
        List(Block.Code(Language.Scala, shown.map(highlighted), List(note), first + 1))

    Block.Diagnostic(tone, location, List(message), excerpt, code = finding.code)

  // A line of Scala, tokenised by harlequin and carried into the model by pyrocosm's compiler
  // bridge; a line that fails to tokenise is shown plain.
  private def highlighted(line: Text): Block.Line =
    safely(Scala.highlight(line).modelLines.head).or(Block.Line(List(pyrocosm.Token.plain(line))))

  // Rule, count, severity: in English for a terminal, and in its reader's language on the
  // dashboard. A check's `name` goes before what the summary says of it in a line, as a
  // command prints it: `otter: 3 violations in 12 files`.
  def summary
    ( findings: List[Finding],
      files:    Int,
      locale:   Locale[Tongue.Chrome] = Tongue.english,
      name:     Optional[Text]        = Unset )
  :   Block =

    given Locale[Tongue.Chrome] = locale
    val rules: List[Text] = findings.map(_.rule).distinct

    val rows: List[Block.Row] =
      rules.map: (rule: Text) =>
        val hits  = findings.filter(_.rule == rule)
        val error = hits.exists(_.error)
        val tone  = if error then Tone.Failure else Tone.Warning

        Block.Row
          ( List
              ( Block.Cell(List(Inline.Toned(tone, Inline.text(named(rule))))),
                Block.Cell(List(Inline.Numeral(hits.size.toDouble, 0))),
                Block.Cell(Inline.text(if error then Phrases.error() else Phrases.warning())) ) )

    val said: Text =
      if findings.nil then Phrases.noViolationsIn(files.show)()
      else Phrases.violationsIn(findings.size.show, files.show)()

    val caption: Text = name.lay(said): (name: Text) => t"$name: $said"

    if rows.nil then Block.Paragraph(List(Inline.Toned(Tone.Success, Inline.text(caption))))
    else
      Block.Table
        ( List
            ( Block.Column(Inline.text(Phrases.rule())),
              Block.Column(Inline.text(Phrases.count()), Block.Alignment.End, numeric = true),
              Block.Column(Inline.text(Phrases.severity())) ),
          rows,
          Inline.text(caption) )

  // The census as a table of indicator and total, with the tree hash it was measured on.
  def census(totals: List[(Text, Int)], files: Int, tree: Text): Block =
    val rows: List[Block.Row] =
      totals.map: (indicator: Text, total: Int) =>
        val count = Block.Cell(List(Inline.Numeral(total.toDouble, 0)))
        Block.Row(List(Block.Cell(Inline.text(indicator)), count))

    if rows.nil then Block.Paragraph(Inline.text(t"Nothing to count in $files files"))
    else
      Block.Table
        ( List
            ( Block.Column(Inline.text(t"Indicator")),
              Block.Column(Inline.text(t"Total"), Block.Alignment.End, numeric = true) ),
          rows,
          Inline.text(t"$files files; input tree $tree") )
