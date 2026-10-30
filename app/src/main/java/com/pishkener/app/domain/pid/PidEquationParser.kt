package com.pishkener.app.domain.pid

import kotlin.math.pow

sealed interface ExpressionNode {
    data class NumberLiteral(val value: Double) : ExpressionNode
    data class ByteVariable(val index: Int) : ExpressionNode // A=0, B=1, ... Z=25, AA=26...
    data class BitExtraction(val byteIndex: Int, val bit: Int) : ExpressionNode // {A:7}
    data class SensorReference(val sensorName: String) : ExpressionNode // VAL{Engine RPM}
    data class BinaryOp(val left: ExpressionNode, val op: Operator, val right: ExpressionNode) : ExpressionNode
    data class UnaryOp(val op: Operator, val child: ExpressionNode) : ExpressionNode
    data class SignedFunction(val child: ExpressionNode, val is16Bit: Boolean = false) : ExpressionNode
}

enum class Operator {
    ADD, SUBTRACT, MULTIPLY, DIVIDE, MODULO, POWER,
    BITWISE_AND, BITWISE_OR,
    LT, GT, LTE, GTE, EQ,
    UNARY_MINUS
}

class PidEquationParser {

    /**
     * Parses an equation string into an AST ExpressionNode
     */
    fun parse(equationStr: String): ExpressionNode {
        val tokens = tokenize(equationStr)
        val parser = TokenParser(tokens)
        return parser.parseExpression()
    }

    /**
     * Evaluates the AST given the received payload bytes and cross-sensor map
     */
    fun evaluate(
        node: ExpressionNode,
        bytes: List<Int>,
        sensorLookup: (String) -> Double = { 0.0 }
    ): Double {
        return when (node) {
            is ExpressionNode.NumberLiteral -> node.value
            is ExpressionNode.ByteVariable -> {
                if (node.index in bytes.indices) bytes[node.index].toDouble() else 0.0
            }
            is ExpressionNode.BitExtraction -> {
                if (node.byteIndex in bytes.indices) {
                    val byteVal = bytes[node.byteIndex]
                    ((byteVal shr node.bit) and 1).toDouble()
                } else 0.0
            }
            is ExpressionNode.SensorReference -> sensorLookup(node.sensorName)
            is ExpressionNode.SignedFunction -> {
                val raw = evaluate(node.child, bytes, sensorLookup)
                if (node.is16Bit) {
                    if (raw >= 32768.0) raw - 65536.0 else raw
                } else {
                    if (raw >= 128.0) raw - 256.0 else raw
                }
            }
            is ExpressionNode.UnaryOp -> {
                val value = evaluate(node.child, bytes, sensorLookup)
                if (node.op == Operator.UNARY_MINUS) -value else value
            }
            is ExpressionNode.BinaryOp -> {
                val left = evaluate(node.left, bytes, sensorLookup)
                val right = evaluate(node.right, bytes, sensorLookup)
                when (node.op) {
                    Operator.ADD -> left + right
                    Operator.SUBTRACT -> left - right
                    Operator.MULTIPLY -> left * right
                    Operator.DIVIDE -> if (right != 0.0) left / right else 0.0
                    Operator.MODULO -> if (right != 0.0) left % right else 0.0
                    Operator.POWER -> left.pow(right)
                    Operator.BITWISE_AND -> (left.toLong() and right.toLong()).toDouble()
                    Operator.BITWISE_OR -> (left.toLong() or right.toLong()).toDouble()
                    Operator.LT -> if (left < right) 1.0 else 0.0
                    Operator.GT -> if (left > right) 1.0 else 0.0
                    Operator.LTE -> if (left <= right) 1.0 else 0.0
                    Operator.GTE -> if (left >= right) 1.0 else 0.0
                    Operator.EQ -> if (left == right) 1.0 else 0.0
                    else -> 0.0
                }
            }
        }
    }

    // Tokenizer
    private sealed interface Token {
        data class Number(val value: Double) : Token
        data class Identifier(val name: String) : Token
        data class Bitmask(val byteIndex: Int, val bit: Int) : Token
        data class SensorRef(val name: String) : Token
        data class Op(val operator: Operator) : Token
        data object OpenParen : Token
        data object CloseParen : Token
    }

    private fun tokenize(input: String): List<Token> {
        val tokens = mutableListOf<Token>()
        var i = 0
        val chars = input.toCharArray()

        while (i < chars.size) {
            val c = chars[i]
            when {
                c.isWhitespace() -> i++
                c.isDigit() || (c == '.' && i + 1 < chars.size && chars[i + 1].isDigit()) -> {
                    val sb = StringBuilder()
                    while (i < chars.size && (chars[i].isDigit() || chars[i] == '.')) {
                        sb.append(chars[i])
                        i++
                    }
                    tokens.add(Token.Number(sb.toString().toDoubleOrNull() ?: 0.0))
                }
                c == '{' -> {
                    // Sub-byte bitmask syntax e.g. {A:7}
                    val close = input.indexOf('}', i)
                    if (close > i) {
                        val inside = input.substring(i + 1, close).trim()
                        val parts = inside.split(":")
                        if (parts.size == 2) {
                            val byteIndex = parseByteIndex(parts[0].trim())
                            val bit = parts[1].trim().toIntOrNull() ?: 0
                            tokens.add(Token.Bitmask(byteIndex, bit))
                        }
                        i = close + 1
                    } else {
                        i++
                    }
                }
                c == 'V' && i + 3 < chars.size && input.startsWith("VAL{", i) -> {
                    val close = input.indexOf('}', i)
                    if (close > i) {
                        val sensorName = input.substring(i + 4, close).trim()
                        tokens.add(Token.SensorRef(sensorName))
                        i = close + 1
                    } else {
                        i++
                    }
                }
                c.isLetter() -> {
                    val sb = StringBuilder()
                    while (i < chars.size && chars[i].isLetter()) {
                        sb.append(chars[i])
                        i++
                    }
                    val id = sb.toString()
                    if (id.equals("SIGNED", ignoreCase = true)) {
                        tokens.add(Token.Identifier("SIGNED"))
                    } else if (id.equals("SIGNED16", ignoreCase = true)) {
                        tokens.add(Token.Identifier("SIGNED16"))
                    } else {
                        val byteIdx = parseByteIndex(id)
                        tokens.add(Token.Identifier(id))
                    }
                }
                c == '+' -> { tokens.add(Token.Op(Operator.ADD)); i++ }
                c == '-' -> { tokens.add(Token.Op(Operator.SUBTRACT)); i++ }
                c == '*' -> { tokens.add(Token.Op(Operator.MULTIPLY)); i++ }
                c == '/' -> { tokens.add(Token.Op(Operator.DIVIDE)); i++ }
                c == '%' -> { tokens.add(Token.Op(Operator.MODULO)); i++ }
                c == '^' -> { tokens.add(Token.Op(Operator.POWER)); i++ }
                c == '&' -> { tokens.add(Token.Op(Operator.BITWISE_AND)); i++ }
                c == '|' -> { tokens.add(Token.Op(Operator.BITWISE_OR)); i++ }
                c == '(' -> { tokens.add(Token.OpenParen); i++ }
                c == ')' -> { tokens.add(Token.CloseParen); i++ }
                c == '<' -> {
                    if (i + 1 < chars.size && chars[i + 1] == '=') {
                        tokens.add(Token.Op(Operator.LTE))
                        i += 2
                    } else {
                        tokens.add(Token.Op(Operator.LT))
                        i++
                    }
                }
                c == '>' -> {
                    if (i + 1 < chars.size && chars[i + 1] == '=') {
                        tokens.add(Token.Op(Operator.GTE))
                        i += 2
                    } else {
                        tokens.add(Token.Op(Operator.GT))
                        i++
                    }
                }
                c == '=' && i + 1 < chars.size && chars[i + 1] == '=' -> {
                    tokens.add(Token.Op(Operator.EQ))
                    i += 2
                }
                else -> i++
            }
        }
        return tokens
    }

    private fun parseByteIndex(token: String): Int {
        val s = token.uppercase()
        return when (s) {
            "A" -> 0; "B" -> 1; "C" -> 2; "D" -> 3; "E" -> 4; "F" -> 5; "G" -> 6
            "H" -> 7; "I" -> 8; "J" -> 9; "K" -> 10; "L" -> 11; "M" -> 12; "N" -> 13
            "O" -> 14; "P" -> 15; "Q" -> 16; "R" -> 17; "S" -> 18; "T" -> 19; "U" -> 20
            "V" -> 21; "W" -> 22; "X" -> 23; "Y" -> 24; "Z" -> 25
            "AA" -> 26; "AB" -> 27; "AC" -> 28; "AD" -> 29; "AE" -> 30
            else -> 0
        }
    }

    private inner class TokenParser(private val tokens: List<Token>) {
        private var pos = 0

        fun parseExpression(): ExpressionNode = parseLogicalOr()

        private fun parseLogicalOr(): ExpressionNode {
            var left = parseBitwiseOr()
            while (match(Operator.BITWISE_OR)) {
                val right = parseBitwiseOr()
                left = ExpressionNode.BinaryOp(left, Operator.BITWISE_OR, right)
            }
            return left
        }

        private fun parseBitwiseOr(): ExpressionNode {
            var left = parseBitwiseAnd()
            while (match(Operator.BITWISE_AND)) {
                val right = parseBitwiseAnd()
                left = ExpressionNode.BinaryOp(left, Operator.BITWISE_AND, right)
            }
            return left
        }

        private fun parseBitwiseAnd(): ExpressionNode {
            var left = parseAddSub()
            while (pos < tokens.size) {
                val t = tokens[pos]
                if (t is Token.Op && (t.operator == Operator.LT || t.operator == Operator.GT ||
                            t.operator == Operator.LTE || t.operator == Operator.GTE || t.operator == Operator.EQ)) {
                    pos++
                    val right = parseAddSub()
                    left = ExpressionNode.BinaryOp(left, t.operator, right)
                } else break
            }
            return left
        }

        private fun parseAddSub(): ExpressionNode {
            var left = parseMulDiv()
            while (pos < tokens.size) {
                val t = tokens[pos]
                if (t is Token.Op && (t.operator == Operator.ADD || t.operator == Operator.SUBTRACT)) {
                    pos++
                    val right = parseMulDiv()
                    left = ExpressionNode.BinaryOp(left, t.operator, right)
                } else break
            }
            return left
        }

        private fun parseMulDiv(): ExpressionNode {
            var left = parsePower()
            while (pos < tokens.size) {
                val t = tokens[pos]
                if (t is Token.Op && (t.operator == Operator.MULTIPLY || t.operator == Operator.DIVIDE || t.operator == Operator.MODULO)) {
                    pos++
                    val right = parsePower()
                    left = ExpressionNode.BinaryOp(left, t.operator, right)
                } else break
            }
            return left
        }

        private fun parsePower(): ExpressionNode {
            var left = parseUnary()
            while (match(Operator.POWER)) {
                val right = parseUnary()
                left = ExpressionNode.BinaryOp(left, Operator.POWER, right)
            }
            return left
        }

        private fun parseUnary(): ExpressionNode {
            if (match(Operator.SUBTRACT)) {
                val child = parseUnary()
                return ExpressionNode.UnaryOp(Operator.UNARY_MINUS, child)
            }
            return parsePrimary()
        }

        private fun parsePrimary(): ExpressionNode {
            if (pos >= tokens.size) return ExpressionNode.NumberLiteral(0.0)

            return when (val t = tokens[pos++]) {
                is Token.Number -> ExpressionNode.NumberLiteral(t.value)
                is Token.Bitmask -> ExpressionNode.BitExtraction(t.byteIndex, t.bit)
                is Token.SensorRef -> ExpressionNode.SensorReference(t.name)
                is Token.Identifier -> {
                    if (t.name.equals("SIGNED", ignoreCase = true) || t.name.equals("SIGNED16", ignoreCase = true)) {
                        val is16 = t.name.equals("SIGNED16", ignoreCase = true)
                        if (pos < tokens.size && tokens[pos] is Token.OpenParen) {
                            pos++ // consume '('
                            val expr = parseExpression()
                            if (pos < tokens.size && tokens[pos] is Token.CloseParen) pos++
                            ExpressionNode.SignedFunction(expr, is16)
                        } else {
                            ExpressionNode.NumberLiteral(0.0)
                        }
                    } else {
                        val byteIdx = parseByteIndex(t.name)
                        ExpressionNode.ByteVariable(byteIdx)
                    }
                }
                is Token.OpenParen -> {
                    val expr = parseExpression()
                    if (pos < tokens.size && tokens[pos] is Token.CloseParen) {
                        pos++
                    }
                    expr
                }
                else -> ExpressionNode.NumberLiteral(0.0)
            }
        }

        private fun match(op: Operator): Boolean {
            if (pos < tokens.size) {
                val t = tokens[pos]
                if (t is Token.Op && t.operator == op) {
                    pos++
                    return true
                }
            }
            return false
        }
    }
}
