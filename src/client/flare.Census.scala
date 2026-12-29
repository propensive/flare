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

import codepages.utf8Codepage
import pyrocosm.{Commit, Fingerprint, Notes, Recordable}

// The census, and where it goes. `flare metrics` counts every project rule's matches and every
// gate's uses across a profile's sources, and records the result in git notes so that the counts
// can be followed commit by commit:
//
//  - the census itself is a note on the git TREE object of exactly the input files (made with a
//    temporary index and `write-tree`), so that identical inputs across commits share one
//    measurement and are never measured twice;
//  - the tree is bound to the HEAD commit, in the index of fingerprints every Pyrocosm tool
//    keeps on a commit, which is what a walk of the history follows to plot a series.
//
// The census is a `Recordable` kind of Pyrocosm's notes, one kind per namespace (`flare` unless
// the profile says otherwise): see `Repository.kind`. An earlier Flare named the tree in a
// pointer note of its own on the commit, a `measurement` entry per profile, which is still
// read where a commit has no binding.
//
// The input tree is a dangling object — no commit refers to it — so `git gc` may prune it once
// it expires. The note survives (it lives in the notes ref), so a stored census is read back
// through the notes ref's own tree, never by asking git to resolve the input tree again.
object Census:
  // The moment of a measurement, as it is written in a note: ISO 8601, in UTC.
  def moment(): Text =
    import calendars.gregorianCalendar
    (now() in unsafely(Timezone(t"UTC"))).show

  case class Measurement
    ( profile:  Text,
      tree:     Text,
      commit:   Text,
      dirty:    Boolean,
      measured: Text,
      flare:    Text,
      files:    Int,
      totals:   List[(Text, Int)],
      perFile:  List[(Text, List[(Text, Int)])] )

  // The census as a kind of Pyrocosm's notes, under a namespace. Its wire form is the text
  // every Flare has written (`body`), not the one a derived codec would give, so that a census
  // already recorded is read, and what reads the notes without Flare still can.
  def recordable(namespace: Text): Measurement is Recordable =
    Recordable.of[Measurement](Repository.kind(namespace))
      ( (measurement: Measurement) => body(measurement).sysData,
        (data: Data) => parse(data.utf8) )

  // The census note, as TEL: totals first, then each file's counts, so a reader — or a chart —
  // that wants only the totals need not read the rest.
  def body(m: Measurement): Text =
    val fixed: List[Text] =
      List
        ( t"tel 1.0", t"", t"profile ${m.profile}", t"tree ${m.tree}", t"commit ${m.commit}",
          t"measured ${m.measured}", t"flare ${m.flare}", t"files ${m.files}" )

    val head: List[Text] = if m.dirty then fixed + List(t"dirty") else fixed

    val totals: List[Text] =
      m.totals.map: (indicator: Text, total: Int) => t"total $indicator $total"

    val files: List[Text] =
      m.perFile.bind[List[Text], Text, List[Text]]: (file: Text, counts: List[(Text, Int)]) =>
        List(t"file $file") + counts.map: (indicator: Text, count: Int) => t"  $indicator $count"

    (head + List(t"") + totals + List(t"") + files).join(t"\n") + t"\n"

  // A census note's body, read back: the inverse of `body`. Each line is one keyword and its
  // atoms, so the lines are split rather than parsed as TEL, whose reader exposes only a
  // compound's first atom; a line indented beneath a `file` is one of that file's counts. A
  // body which names no profile is not a census.
  def parse(body: Text): Optional[Measurement] =
    val lines: List[Text] = body.cut(t"\n")

    def value(keyword: Text): Optional[Text] =
      lines.filter(_.starts(t"$keyword ")).head.let(_.skip(keyword.length + 1))

    def count(line: Text): List[(Text, Int)] = line.trim.cut(t" ") match
      case indicator :: count :: _ =>
        safely(count.as[Int]).lay(Nil: List[(Text, Int)]): (n: Int) => List((indicator, n))

      case _ => Nil

    val totals: List[(Text, Int)] =
      lines.filter(_.starts(t"total "))
      . bind[List[(Text, Int)], (Text, Int), List[(Text, Int)]]: (line: Text) =>
          count(line.skip(6))

    // The files, each with the indented lines which follow it, in the order they were written.
    def files(lines: List[Text], done: List[(Text, List[(Text, Int)])])
    :   List[(Text, List[(Text, Int)])] =

      lines match
        case head :: tail if head.starts(t"file ") =>
          val (indented, others) = tail.stdlib.span(_.starts(t"  "))
          val own: List[Text] = List.from(indented)
          val rest: List[Text] = List.from(others)

          val counts: List[(Text, Int)] =
            own.bind[List[(Text, Int)], (Text, Int), List[(Text, Int)]](count(_))

          files(rest, (head.skip(5), counts) :: done)

        case _ :: tail => files(tail, done)
        case _         => List.from(done.stdlib.reverse)

    value(t"profile").let: (profile: Text) =>
      Measurement
        ( profile, value(t"tree").or(t""), value(t"commit").or(t""), lines.has(t"dirty"),
          value(t"measured").or(t""), value(t"flare").or(t""),
          value(t"files").let { (files: Text) => safely(files.trim.as[Int]) }.or(0), totals,
          files(lines, Nil) )

  // A census read back from the notes: the commit it was recorded on, when that commit was
  // made, the tree it measured, and its totals.
  case class Record(commit: Text, time: Long, tree: Text, files: Int, totals: List[(Text, Int)])

  // The tree an earlier Flare's pointer note on a commit names for a profile, from the
  // `measurement` entries it appended; `Unset` when the commit carries no such note, or none
  // for this profile.
  private def pointed(repository: Repository, namespace: Text, profile: Text, commit: Text)
  :   Optional[Text] =

    repository.note(namespace, commit).let: (pointer: Text) =>
      safely(pointer.read[Tel]).let: (tel: Tel) =>
        tel.fields(t"measurement").to[List]
        . filter: (m: Tel) => m.field(t"profile").let(_.primaryAtom) == profile
        . bind[List[Text], Text, List[Text]]: (m: Tel) =>
            m.field(t"tree").lay(Nil: List[Text]): (tree: Tel) => List(tree.primaryAtom)

        . head

  // The census of a profile recorded for a commit: the newest of the trees bound to the
  // commit which has one for the profile, or the one an earlier Flare's pointer names.
  def recorded(repository: Repository, namespace: Text, profile: Text, commit: Text)
  :   Optional[Measurement] =

    given Measurement is Recordable = recordable(namespace)

    def recur(trees: List[Text]): Optional[Measurement] = trees match
      case tree :: more =>
        repository.read[Measurement](namespace, tree).let: (measurement: Measurement) =>
          if measurement.profile == profile then measurement else Unset

        . or(recur(more))

      case _ => Unset

    recur(repository.bound(commit)).or:
      pointed(repository, namespace, profile, commit).let: (tree: Text) =>
        repository.read[Measurement](namespace, tree)

  // The censuses recorded for a profile along the history behind HEAD, oldest first: each of
  // the latest `limit` commits which has a tree bound to it, or an earlier Flare's pointer
  // note, resolved to the measurement it names. A commit whose measurement has been lost is
  // passed over.
  def history(repository: Repository, namespace: Text, profile: Text, limit: Int): List[Record] =
    val noted: List[Text] = repository.noted(namespace)

    val records: List[Record] =
      repository.log(limit).filter: (entry: Repository.Entry) => noted.exists(_ == entry.hash)
      . bind[List[Record], Record, List[Record]]: (entry: Repository.Entry) =>
          recorded(repository, namespace, profile, entry.hash).let: (m: Measurement) =>
            List(Record(entry.hash, entry.time, m.tree, m.files, m.totals))

          . or(Nil)

    val oldestFirst: List[Record] = List.from(records.stdlib.reverse)
    oldestFirst

  // Sum the per-file counts into totals, sorted by indicator.
  def totals(perFile: List[(Text, List[(Text, Int)])]): List[(Text, Int)] =
    val all: List[(Text, Int)] =
      perFile.bind[List[(Text, Int)], (Text, Int), List[(Text, Int)]](_(1))

    val indicators: List[Text] = List.from(all.map(_(0)).distinct.stdlib.sortBy(_.s))

    indicators.map: (indicator: Text) =>
      (indicator, all.filter(_(0) == indicator).map(_(1)).stdlib.sum)

object Repository:
  case class Entry(hash: Text, time: Long)

  // The repository containing `root`, or `Unset` when it is not inside a git work tree.
  def locate(root: Text): Optional[Repository] = Notes.locate(root).let(Repository(_))

  // Flare's notes live under `refs/notes/pyrocosm/`, as every Pyrocosm tool's do, one kind per
  // namespace: the default census namespace `flare` is the kind `flare-census`, a profile's own
  // is itself, and a rule's `flare-assess/<rule>` is `flare-assess-<rule>`. Each was kept at
  // `refs/notes/<namespace>` before, which is still read, so that a census recorded by an
  // earlier flare is not lost.
  def kind(namespace: Text): Text =
    if namespace == t"flare" then t"flare-census" else namespace.sub(t"/", t"-")

  def legacy(namespace: Text): Text = t"refs/notes/$namespace"

  // The notes ref a namespace's records are written to, as a message names it.
  def ref(namespace: Text): Text = Notes.ref(kind(namespace))

// The git repository a project root sits in, and the operations the census needs of it, each
// Pyrocosm's `Notes`.
class Repository(notes: Notes):
  import Repository.{kind, legacy}

  private def fingerprint(hash: Text): Fingerprint = Fingerprint.unsafe(hash)

  def head(): Optional[Text] = safely(notes.head()).or(Unset).let(_.text)

  // Whether any tracked file differs from HEAD: a measurement of a dirty tree is still a
  // measurement, but the pointer note should say so.
  def dirty(): Boolean = safely(notes.dirty()).or(false)

  // The tree object of exactly `files`, written under a throwaway index so the real index and the
  // work tree are untouched.
  def inputTree(files: List[Text]): Optional[Text] = safely(notes.tree(files)).let(_.text)

  // The latest `limit` commits behind HEAD, newest first, with their commit times.
  def log(limit: Int): List[Repository.Entry] =
    safely(notes.log(t"HEAD", limit)).or(Nil).map: (commit, time) =>
      Repository.Entry(commit.text, time)

  // The objects which may carry a record of the namespace: every commit a fingerprint is bound
  // to, and what is annotated under the namespace, where it is now and where it was.
  def noted(namespace: Text): List[Text] =
    val bound: List[Text] = safely(notes.notedAt(Notes.index)).or(Nil).map(_.text)
    val current: List[Text] = safely(notes.noted(kind(namespace))).or(Nil).map(_.text)
    val earlier: List[Text] = safely(notes.notedAt(legacy(namespace))).or(Nil).map(_.text)
    List.from((bound.stdlib ++ current.stdlib ++ earlier.stdlib).distinct)

  // The trees bound to a commit, newest first; and binding one, which is done once.
  def bound(commit: Text): List[Text] =
    safely(notes.fingerprints(Commit.unsafe(commit))).or(Nil).map(_.text)

  def bind(commit: Text, tree: Text): Boolean =
    safely(notes.bind(Commit.unsafe(commit), fingerprint(tree))).present

  // A record of a kind on an object: where the kind's notes are, or, failing that, where an
  // earlier Flare kept the namespace's. A note which is not of the kind is no record.
  def read[value: Recordable as recordable](namespace: Text, hash: Text): Optional[value] =
    safely(notes.read[value](fingerprint(hash))).or(Unset).or:
      safely(notes.noteAt(legacy(namespace), fingerprint(hash))).or(Unset)
      . let(recordable.decode(_))

  def write[value: Recordable](hash: Text, value: value): Boolean =
    safely(notes.write[value](fingerprint(hash), value)).present

  def resolve(refspec: Text): Optional[Text] = safely(notes.resolve(refspec)).or(Unset).let(_.text)
  def objectType(hash: Text): Optional[Text] = safely(notes.objectType(hash)).or(Unset)

  // A note's body, if the object has one under the namespace: through the notes ref's own tree
  // where the annotated object has been pruned, and at the namespace's earlier ref otherwise.
  def noteData(namespace: Text, hash: Text): Optional[Data] =
    safely(notes.note(kind(namespace), fingerprint(hash))).or(Unset)
    . or(safely(notes.noteAt(legacy(namespace), fingerprint(hash))).or(Unset))

  def note(namespace: Text, hash: Text): Optional[Text] = noteData(namespace, hash).let(_.utf8)

  // Writes `data` into the object store as a blob and returns its hash: how a definition's
  // normalised text becomes its digest.
  def writeBlob(data: Data): Optional[Text] = safely(notes.blob(data)).or(Unset).let(_.text)
  def writeBlob(text: Text): Optional[Text] = writeBlob(text.sysData)
