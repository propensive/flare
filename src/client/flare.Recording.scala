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
import pyrocosm.Recordable

// Where `flare assess` keeps its records (see `Verdicts` for what they are): a judgement on
// each definition's blob and an assessment on the input tree, both `Recordable` kinds of
// Pyrocosm's notes (one kind per rule: see `Repository.kind`), and the tree bound to the commit
// in the index of fingerprints every Pyrocosm tool keeps there. An earlier Flare named the tree
// in a pointer note of its own on the commit, which is still read where there is no binding.
object Recording:
  def namespace(rule: Text): Text = t"flare-assess/$rule"

  // The two records as kinds of note, whose bodies are BinTEL, as they have always been.
  def judgements(rule: Text): Verdicts.Judgement is Recordable =
    Recordable.of[Verdicts.Judgement](Repository.kind(namespace(rule)))
      ( (judgement: Verdicts.Judgement) => Verdicts.encode(judgement),
        (data: Data) => Verdicts.decodeJudgement(data) )

  def assessments(rule: Text): Verdicts.Assessment is Recordable =
    Recordable.of[Verdicts.Assessment](Repository.kind(namespace(rule)))
      ( (assessment: Verdicts.Assessment) => Verdicts.encode(assessment),
        (data: Data) => Verdicts.decodeAssessment(data) )

  // The tree an earlier Flare's pointer note on a commit names for a rule; `Unset` when the
  // commit carries none.
  private def pointed(repository: Repository, rule: Text, commit: Text): Optional[Text] =
    repository.note(namespace(rule), commit).let: (pointer: Text) =>
      safely(pointer.read[Tel]).let: (tel: Tel) =>
        val entries: List[Tel] = tel.fields(t"assessment").to[List]
        val ours: List[Tel] = entries.filter(_.field(t"rule").let(_.primaryAtom) == rule)
        ours.head.let(_.field(t"tree")).let(_.primaryAtom)

  // The assessment under a rule recorded for a commit: that of the newest tree bound to the
  // commit which has one, or of the tree an earlier Flare's pointer names.
  def recorded(repository: Repository, rule: Text, commit: Text): Optional[Verdicts.Assessment] =
    def recur(trees: List[Text]): Optional[Verdicts.Assessment] = trees match
      case tree :: more => assessment(repository, rule, tree).or(recur(more))
      case _            => Unset

    recur(repository.bound(commit)).or:
      pointed(repository, rule, commit).let(assessment(repository, rule, _))

  // A stored judgement for a definition, if one exists and was made under the same rule,
  // rubric, criteria and model. A rubric and the criteria are each given by every digest a
  // Flare has recorded them under, the current one first.
  def judgement
    ( repository: Repository,
      rule:       Text,
      digest:     Text,
      rubric:     List[Text],
      criteria:   List[Text],
      model:      Text )
  :   Optional[Verdicts.Judgement] =

    given Verdicts.Judgement is Recordable = judgements(rule)

    repository.read[Verdicts.Judgement](namespace(rule), digest).let:
      (judgement: Verdicts.Judgement) =>
        val same: Boolean =
          rubric.has(judgement.rubric) && criteria.has(judgement.criteria) &&
            judgement.model == model

        if same then judgement else Unset

  def record(repository: Repository, judgement: Verdicts.Judgement): Boolean =
    given Verdicts.Judgement is Recordable = judgements(judgement.rule)
    repository.write(judgement.digest, judgement)

  // An assessment recorded on a tree, where the note there is one of this rule's.
  def assessment(repository: Repository, rule: Text, tree: Text): Optional[Verdicts.Assessment] =
    given Verdicts.Assessment is Recordable = assessments(rule)

    repository.read[Verdicts.Assessment](namespace(rule), tree).let:
      (assessment: Verdicts.Assessment) => if assessment.rule == rule then assessment else Unset

  def record(repository: Repository, assessment: Verdicts.Assessment): Boolean =
    given Verdicts.Assessment is Recordable = assessments(assessment.rule)
    repository.write(assessment.tree, assessment)
