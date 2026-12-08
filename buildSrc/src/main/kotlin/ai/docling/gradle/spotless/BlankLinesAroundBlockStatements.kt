package ai.docling.gradle.spotless

import com.diffplug.spotless.FormatterFunc
import com.diffplug.spotless.FormatterStep
import com.diffplug.spotless.SerializedFunction
import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ParserConfiguration.LanguageLevel
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.nodeTypes.NodeWithBody
import com.github.javaparser.ast.stmt.BlockStmt
import com.github.javaparser.ast.stmt.IfStmt
import com.github.javaparser.ast.stmt.LabeledStmt
import com.github.javaparser.ast.stmt.Statement
import com.github.javaparser.ast.stmt.SwitchEntry
import com.github.javaparser.ast.stmt.SwitchStmt
import com.github.javaparser.ast.stmt.SynchronizedStmt
import com.github.javaparser.ast.stmt.TryStmt

/**
 * A Spotless step that separates a statement with a braced body (`if`, `for`, `while`, `do`, `try`,
 * `switch`, `synchronized` or a nested block) from the statements around it by a blank line, except at
 * the start or end of its enclosing block. The statements of a colon-style `case` are separated the same
 * way.
 *
 * The step parses the source and only inserts or removes whole blank lines between the statements of a
 * block, and never inside a comment, so string literals, text blocks and comments are never changed. A
 * blank line is inserted right after the previous statement (and after a comment that starts on its
 * line), so a comment stays with the statement it describes.
 */
object BlankLinesAroundBlockStatements {
  const val NAME = "blankLinesAroundBlockStatements"

  /** Changing this value makes Spotless format the files again, so change it when the rule changes. */
  private const val RULE_VERSION = "1"

  /** The Spotless step. */
  fun create(): FormatterStep = FormatterStep.create(NAME, RULE_VERSION, FormatterFactory())

  /**
   * Formats a Java source file with `\n` line endings, as Spotless passes it to its steps.
   *
   * @throws IllegalArgumentException if the source can't be parsed
   */
  fun format(source: String): String {
    val result = JavaParser(ParserConfiguration().setLanguageLevel(LanguageLevel.BLEEDING_EDGE)).parse(source)
    val unit = result.result
      .filter { result.isSuccessful }
      .orElseThrow { IllegalArgumentException("Can't parse the source: ${result.problems}") }
    val edits = Edits(source.split("\n"), commentRanges(unit))

    unit.findAll(BlockStmt::class.java).forEach(edits::addBlock)
    unit.findAll(SwitchEntry::class.java).forEach(edits::addSwitchEntry)

    return edits.apply()
  }

  /** Whether a statement has a braced body. */
  internal fun isBlockStatement(statement: Statement): Boolean = when (statement) {
    is IfStmt -> statement.thenStmt.isBlockStmt || statement.elseStmt.map(::isBlockStatement).orElse(false)
    is LabeledStmt -> isBlockStatement(statement.statement)
    is NodeWithBody<*> -> statement.body.isBlockStmt
    is BlockStmt, is TryStmt, is SwitchStmt, is SynchronizedStmt -> true
    else -> false
  }

  /** The 1-based line ranges of the comments, including the ones JavaParser doesn't attach to a node. */
  private fun commentRanges(unit: CompilationUnit): List<IntRange> = unit.allComments
    .mapNotNull { it.range.orElse(null) }
    .map { it.begin.line..it.end.line }

  /** The first line of a statement, including the comment in front of it. */
  private fun firstLine(statement: Statement): Int {
    val line = statement.begin.orElseThrow().line
    return statement.comment.flatMap { it.begin }.map { minOf(it.line, line) }.orElse(line)
  }

  /** The last line of a statement, including a comment that ends after it. */
  private fun lastLine(statement: Statement): Int {
    val line = statement.end.orElseThrow().line
    return statement.comment.flatMap { it.end }.map { maxOf(it.line, line) }.orElse(line)
  }

  /** Creates the formatter function. It's a class rather than a lambda, so Spotless can serialize the step. */
  private class FormatterFactory : SerializedFunction<String, FormatterFunc> {
    override fun apply(ruleVersion: String): FormatterFunc = FormatterFunc { format(it) }
  }

  /** The line edits for one source file, collected first and applied in a single pass. */
  private class Edits(private val lines: List<String>, private val commentRanges: List<IntRange>) {
    /** 1-based numbers of the lines that a comment covers. */
    private val commentLines = commentRanges.flatten().toSet()

    /** 1-based numbers of the blank lines to remove. */
    private val removals = mutableSetOf<Int>()

    /** 1-based numbers of the lines to insert a blank line after. */
    private val insertions = mutableSetOf<Int>()

    fun addBlock(block: BlockStmt) {
      val statements = block.statements
      val range = block.range.orElse(null)

      if (statements.isNotEmpty() && (range != null)) {
        if (isBlockStatement(statements.first())) {
          removeBlankLines(range.begin.line + 1, firstLine(statements.first()) - 1)
        }

        separateStatements(statements)

        if (isBlockStatement(statements.last())) {
          removeBlankLines(lastLine(statements.last()) + 1, range.end.line - 1)
        }
      }
    }

    /**
     * Separates the statements of a colon-style `case`. Blank lines before the first statement and after
     * the last one are left alone, since there are no braces, and a blank line before the next `case` is
     * often intended.
     */
    fun addSwitchEntry(entry: SwitchEntry) {
      separateStatements(entry.statements)
    }

    private fun separateStatements(statements: List<Statement>) {
      for ((previous, next) in statements.zipWithNext()) {
        if (isBlockStatement(previous) || isBlockStatement(next)) {
          separate(previous, next)
        }
      }
    }

    /**
     * Inserts a blank line between two statements, unless there is one already. A comment that JavaParser
     * attaches to the next statement but that starts on the line of the previous one, like a trailing
     * comment, doesn't count as the start of the next statement.
     */
    private fun separate(previous: Statement, next: Statement) {
      val from = lineAfterComments(lastLine(previous))
      val to = firstLine(next).takeIf { it > from } ?: next.begin.orElseThrow().line

      if ((from < to) && ((from + 1) until to).none(::isBlank)) {
        insertions += from
      }
    }

    /**
     * The line itself, or the last line of a comment that starts by that line and continues past it, like a
     * block comment after a statement that JavaParser doesn't attach to any node. Inserting a blank line
     * after it keeps the blank line out of the comment.
     */
    private tailrec fun lineAfterComments(line: Int): Int {
      val commentEnd = commentRanges.filter { (it.first <= line) && (it.last > line) }.maxOfOrNull { it.last }
      return if (commentEnd == null) line else lineAfterComments(commentEnd)
    }

    private fun removeBlankLines(from: Int, to: Int) {
      removals += (from..to).filter(::isBlank)
    }

    /** Whether a 1-based line is blank and not part of a comment, like a blank line in a block comment. */
    private fun isBlank(line: Int): Boolean = lines[line - 1].isBlank() && (line !in commentLines)

    fun apply(): String = lines
      .withIndex()
      .flatMap { (index, text) ->
        val line = index + 1
        listOfNotNull(text.takeIf { line !in removals }, "".takeIf { line in insertions })
      }
      .joinToString("\n")
  }
}
