package ai.docling.gradle.spotless

import com.diffplug.spotless.FormatterFunc
import com.diffplug.spotless.FormatterStep
import com.diffplug.spotless.SerializedFunction
import com.github.javaparser.JavaParser
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ParserConfiguration.LanguageLevel
import com.github.javaparser.ast.expr.BinaryExpr
import com.github.javaparser.ast.expr.BinaryExpr.Operator
import com.github.javaparser.ast.expr.ConditionalExpr
import com.github.javaparser.ast.expr.Expression

/**
 * Wraps comparisons and `instanceof` checks used as operands of `&&` or `||` or as ternary conditions.
 * A ternary also wraps its whole logical condition, as in `((a != null) && enabled) ? a : fallback`.
 * JavaParser represents an already-parenthesized operand as an enclosed expression, so matching only
 * the immediate operand leaves existing parentheses intact on subsequent passes.
 */
object CompoundExpressionParentheses {
  /** Bump when the rule changes so Spotless invalidates its cached results. */
  private const val RULE_VERSION = "1"
  private val logical = setOf(Operator.AND, Operator.OR)
  private val comparisons = setOf(
    Operator.LESS, Operator.LESS_EQUALS, Operator.GREATER, Operator.GREATER_EQUALS,
    Operator.EQUALS, Operator.NOT_EQUALS
  )

  fun create(): FormatterStep =
    FormatterStep.create("compoundExpressionParentheses", RULE_VERSION, FormatterFactory())

  private class FormatterFactory : SerializedFunction<String, FormatterFunc> {
    override fun apply(ruleVersion: String): FormatterFunc = FormatterFunc { format(it) }
  }

  /**
   * Inserts parentheses into the original source, preserving comments, literals, and whitespace.
   * Spotless supplies LF-normalized input.
   *
   * @throws IllegalArgumentException if JavaParser cannot parse the source
   */
  fun format(source: String): String {
    // Count each tab as one character so parser columns map directly to offsets within a source line.
    val configuration = ParserConfiguration().setLanguageLevel(LanguageLevel.BLEEDING_EDGE).setTabSize(1)
    val result = JavaParser(configuration).parse(source)
    val unit = result.result
      .filter { result.isSuccessful }
      .orElseThrow { IllegalArgumentException("Can't parse the source: ${result.problems}") }
    val lineStarts = listOf(0) + source.indices.filter { source[it] == '\n' }.map { it + 1 }
    val insertions = sortedMapOf<Int, StringBuilder>()

    fun wrap(expression: Expression) {
      val range = expression.range.orElseThrow()
      // JavaParser ranges are one-based and inclusive. Insert just before the start and just after the end.
      val start = lineStarts[range.begin.line - 1] + range.begin.column - 1
      val end = lineStarts[range.end.line - 1] + range.end.column
      // A ternary condition and its first or last operand can need parentheses at the same offset.
      insertions.getOrPut(start) { StringBuilder() }.append('(')
      insertions.getOrPut(end) { StringBuilder() }.append(')')
    }

    unit.findAll(BinaryExpr::class.java)
      .filter { it.operator in logical }
      .flatMap { listOf(it.left, it.right) }
      .filter { it.isComparison() }
      .forEach(::wrap)
    unit.findAll(ConditionalExpr::class.java)
      .map { it.condition }
      .filter { it.isComparison() || ((it is BinaryExpr) && (it.operator in logical)) }
      .forEach(::wrap)

    return buildString {
      var previous = 0
      for ((offset, parentheses) in insertions) {
        append(source, previous, offset)
        append(parentheses)
        previous = offset
      }
      append(source, previous, source.length)
    }
  }

  private fun Expression.isComparison(): Boolean =
    isInstanceOfExpr || ((this is BinaryExpr) && (operator in comparisons))
}
