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
import com.github.javaparser.ast.stmt.SwitchStmt
import com.github.javaparser.ast.stmt.SynchronizedStmt
import com.github.javaparser.ast.stmt.TryStmt

/**
 * A Spotless step that separates a statement with a braced body (`if`, `for`, `while`, `do`, `try`,
 * `switch`, `synchronized` or a nested block) from the statements around it by a blank line, except at
 * the start or end of its enclosing block.
 *
 * The step parses the source and only inserts or removes whole blank lines between the statements of a
 * block, so string literals, text blocks and comments are never changed. A blank line is inserted right
 * after the previous statement, so a comment stays with the statement it describes.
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
    val edits = Edits(source.split("\n"), commentLines(unit))

    unit.findAll(BlockStmt::class.java).forEach(edits::addBlock)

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

  /** The 1-based numbers of the lines that a comment covers. */
  private fun commentLines(unit: CompilationUnit): Set<Int> = unit.allComments
    .mapNotNull { it.range.orElse(null) }
    .flatMap { it.begin.line..it.end.line }
    .toSet()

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
  private class Edits(private val lines: List<String>, private val commentLines: Set<Int>) {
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

        for ((previous, next) in statements.zipWithNext()) {
          if (isBlockStatement(previous) || isBlockStatement(next)) {
            separate(previous, next)
          }
        }

        if (isBlockStatement(statements.last())) {
          removeBlankLines(lastLine(statements.last()) + 1, range.end.line - 1)
        }
      }
    }

    /** Inserts a blank line between two statements, unless there is one already. */
    private fun separate(previous: Statement, next: Statement) {
      val from = lastLine(previous)
      val to = firstLine(next)

      if ((from < to) && ((from + 1) until to).none(::isBlank)) {
        insertions += from
      }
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
