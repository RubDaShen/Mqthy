package com.rubdashen.mqthy

/**
 * README §14 — a **Pratt parser** over the token stream.
 *
 * The EBNF in §14 documents precedence; this implements it. Pratt handles precedence
 * and unary minus more cleanly than recursive descent at this grammar's shape, and it
 * makes adding operators in later versions trivial — a new binding power rather than a
 * new production tier.
 *
 * Two things happen here that the grammar does not show:
 *
 *  - **Operators desugar into calls** (§4.2). `1 + 3` and `add(1, 3)` leave this parser
 *    as the same node kind, so everything downstream has one path to maintain.
 *  - **Unary minus desugars to `negate`** (§4.5). `-4` is `negate(4)`, which is also why
 *    there is no negative-number literal.
 *
 * Every node it builds carries a span covering its entire subtree (§7).
 */
class Parser(private val tokens: List<Token>) {

    private var position = 0

    private companion object {
        /** `expression = term { ( "+" | "-" ) term }` (§14). */
        const val BP_ADDITIVE = 10

        /** `term = factor { ( "*" | "/" ) factor }` (§14). */
        const val BP_MULTIPLICATIVE = 20

        /** `factor = [ "-" ] primary` — binds tighter than any infix operator. */
        const val BP_UNARY = 30
    }

    fun parseProgram(): Program {
        val declarations = mutableListOf<Declaration>()
        while (peek().kind != TokenKind.END_OF_FILE) {
            declarations += parseDeclaration()
        }
        val span = when {
            declarations.isEmpty() -> peek().span
            else -> declarations.first().span.through(declarations.last().span)
        }
        return Program(declarations, span)
    }

    /** `declaration = ( "val" | "var" ) identifier [ ":" type ] "=" expression ";"` (§14). */
    private fun parseDeclaration(): Declaration {
        val keyword = peek()
        val binding = when (keyword.kind) {
            TokenKind.VAL -> Binding.VAL
            TokenKind.VAR -> Binding.VAR
            else -> throw unexpected(keyword, "a declaration starting with 'val' or 'var'")
        }
        advance()

        val nameToken = expect(TokenKind.IDENTIFIER, "a name for the value")

        var declaredType: TypeName? = null
        var declaredTypeSpan: Span? = null
        if (peek().kind == TokenKind.COLON) {
            advance()
            val typeToken = expect(TokenKind.IDENTIFIER, "a type name after ':'")
            declaredType = TypeName.fromSourceName(typeToken.text)
                ?: throw MqthyCompileError(
                    typeToken.span,
                    "'" + typeToken.text + "' is not a type. Expected one of: " +
                        TypeName.entries.joinToString(", ") { it.sourceName },
                )
            declaredTypeSpan = typeToken.span
        }

        expect(TokenKind.EQUALS, "'=' after the declaration head")
        val initializer = parseExpression(0)
        val semicolon = expect(TokenKind.SEMICOLON, "';' to end the declaration")

        return Declaration(
            binding = binding,
            name = nameToken.text,
            nameSpan = nameToken.span,
            declaredType = declaredType,
            declaredTypeSpan = declaredTypeSpan,
            initializer = initializer,
            span = keyword.span.through(semicolon.span),
        )
    }

    /**
     * The Pratt loop. Parses a prefix, then absorbs infix operators while they bind at
     * least as tightly as [minBindingPower].
     *
     * Every operator here is left-associative, which is what `bindingPower + 1` on the
     * right-hand side buys: `1 - 2 - 3` groups as `(1 - 2) - 3`.
     */
    private fun parseExpression(minBindingPower: Int): Expr {
        var left = parsePrefix()

        while (true) {
            val operator = peek()
            val bindingPower = infixBindingPower(operator.kind) ?: break
            if (bindingPower < minBindingPower) break

            advance()
            val right = parseExpression(bindingPower + 1)
            val function = infixFunction(operator.kind)

            // §4.2 — the operator is gone by the time anything downstream sees this.
            left = Call(
                function = function,
                arguments = listOf(
                    Argument(name = null, nameSpan = null, value = left, span = left.span),
                    Argument(name = null, nameSpan = null, value = right, span = right.span),
                ),
                span = left.span.through(right.span),
            )
        }

        return left
    }

    /** `primary = number | identifier | call | "(" expression ")"`, plus unary minus. */
    private fun parsePrefix(): Expr {
        val token = peek()
        return when (token.kind) {
            TokenKind.NUMBER -> {
                advance()
                numberLiteral(token)
            }

            TokenKind.MINUS -> {
                advance()
                // §4.5 — `-4` is `negate(4)`; there is no negative literal.
                val operand = parseExpression(BP_UNARY)
                Call(
                    function = Func.NEGATE,
                    arguments = listOf(
                        Argument(name = null, nameSpan = null, value = operand, span = operand.span),
                    ),
                    span = token.span.through(operand.span),
                )
            }

            TokenKind.LEFT_PAREN -> {
                advance()
                val inner = parseExpression(0)
                val closing = expect(TokenKind.RIGHT_PAREN, "')' to close the group")
                // The parentheses are part of what the programmer wrote, so the span
                // covers them even though they leave no node behind (§7).
                inner.withSpan(token.span.through(closing.span))
            }

            TokenKind.FUNC -> parseCall(token)

            TokenKind.IDENTIFIER -> {
                advance()
                // v0.1 has no user-defined functions (§11), so a name with an argument
                // list after it is a function name that is not one. Left to be read as a
                // value, the complaint would be about the '(' and say nothing useful.
                if (peek().kind == TokenKind.LEFT_PAREN) {
                    throw MqthyCompileError(
                        token.span,
                        "'" + token.text + "' is not a function. Expected one of: " +
                            Func.entries.joinToString(", ") { it.surfaceName },
                    )
                }
                VarRef(token.text, token.span)
            }

            else -> throw unexpected(token, "an expression")
        }
    }

    /** `call = funcname "(" [ arglist ] ")"` (§14). */
    private fun parseCall(nameToken: Token): Expr {
        val function = Func.fromSourceName(nameToken.text)
            ?: throw unexpected(nameToken, "a known function")
        advance()

        expect(TokenKind.LEFT_PAREN, "'(' after '" + function.surfaceName + "'")

        val arguments = mutableListOf<Argument>()
        if (peek().kind != TokenKind.RIGHT_PAREN) {
            while (true) {
                arguments += parseArgument()
                if (peek().kind != TokenKind.COMMA) break
                advance()
            }
        }
        val closing = expect(TokenKind.RIGHT_PAREN, "')' to close the argument list")

        val span = nameToken.span.through(closing.span)
        return Call(function, resolveArguments(function, arguments, span), span)
    }

    /** `arg = [ identifier "=" ] expression` (§14). */
    private fun parseArgument(): Argument {
        val first = peek()
        // Two tokens of lookahead is what tells `value=2` from a bare expression that
        // happens to start with an identifier.
        val isNamed = first.kind == TokenKind.IDENTIFIER && peek(1).kind == TokenKind.EQUALS
        if (!isNamed) {
            val value = parseExpression(0)
            return Argument(name = null, nameSpan = null, value = value, span = value.span)
        }
        advance()
        advance()
        val value = parseExpression(0)
        return Argument(
            name = first.text,
            nameSpan = first.span,
            value = value,
            span = first.span.through(value.span),
        )
    }

    /**
     * Checks arity and named arguments, and puts the result in canonical parameter
     * order so that `root(index=2, value=4)` and `root(value=4, index=2)` produce
     * identical argument lists.
     *
     * These are static, textual failures with no value to hand back, so they are
     * compile errors rather than `undefined` (§5).
     *
     * Positional and named arguments may not be mixed. The grammar permits it, but the
     * only function with named parameters is `root` (§4.3) and every use of it in the
     * README names both arguments or neither; allowing half-named calls would buy an
     * ordering rule nobody needs.
     */
    private fun resolveArguments(
        function: Func,
        arguments: List<Argument>,
        callSpan: Span,
    ): List<Argument> {
        if (arguments.size != function.arity) {
            val plural = if (function.arity == 1) "" else "s"
            throw MqthyCompileError(
                callSpan,
                "'" + function.surfaceName + "' takes exactly " + function.arity +
                    " argument" + plural + ", got " + arguments.size,
            )
        }

        val named = arguments.filter { it.name != null }
        if (named.isEmpty()) return arguments

        if (named.size != arguments.size) {
            val positional = arguments.first { it.name == null }
            throw MqthyCompileError(
                positional.span,
                "'" + function.surfaceName + "' mixes named and positional arguments. " +
                    "Name all of them or none.",
            )
        }

        if (function.parameterNames.isEmpty()) {
            val first = named.first()
            throw MqthyCompileError(
                first.nameSpan ?: first.span,
                "'" + function.surfaceName + "' has no named parameters, so '" +
                    first.name + "=' is not allowed. Pass its arguments positionally.",
            )
        }

        for (argument in named) {
            if (argument.name !in function.parameterNames) {
                throw MqthyCompileError(
                    argument.nameSpan ?: argument.span,
                    "'" + function.surfaceName + "' has no parameter '" + argument.name +
                        "'. Expected: " + function.parameterNames.joinToString(", "),
                )
            }
        }

        val seen = mutableSetOf<String>()
        for (argument in named) {
            if (!seen.add(argument.name!!)) {
                throw MqthyCompileError(
                    argument.nameSpan ?: argument.span,
                    "'" + argument.name + "' is given twice",
                )
            }
        }

        return function.parameterNames.map { parameter -> named.first { it.name == parameter } }
    }

    private fun numberLiteral(token: Token): NumberLit {
        // §4.5 — kept as digits. The value layer converts exactly; nothing here ever
        // touches a Double.
        val dot = token.text.indexOf('.')
        return if (dot < 0) {
            NumberLit(token.text, null, token.span)
        } else {
            NumberLit(token.text.substring(0, dot), token.text.substring(dot + 1), token.span)
        }
    }

    private fun infixBindingPower(kind: TokenKind): Int? = when (kind) {
        TokenKind.PLUS, TokenKind.MINUS -> BP_ADDITIVE
        TokenKind.STAR, TokenKind.SLASH -> BP_MULTIPLICATIVE
        else -> null
    }

    private fun infixFunction(kind: TokenKind): Func = when (kind) {
        TokenKind.PLUS -> Func.ADD
        TokenKind.MINUS -> Func.SUBTRACT
        TokenKind.STAR -> Func.MULTIPLY
        TokenKind.SLASH -> Func.DIVIDE
        else -> error("$kind is not an infix operator")
    }

    private fun peek(lookahead: Int = 0): Token =
        tokens[minOf(position + lookahead, tokens.lastIndex)]

    private fun advance(): Token =
        tokens[position].also { if (position < tokens.lastIndex) position++ }

    private fun expect(kind: TokenKind, description: String): Token {
        val token = peek()
        if (token.kind != kind) throw unexpected(token, description)
        advance()
        return token
    }

    private fun unexpected(token: Token, expected: String): MqthyCompileError {
        val found = if (token.kind == TokenKind.END_OF_FILE) "end of file" else "'" + token.text + "'"
        return MqthyCompileError(token.span, "expected " + expected + ", found " + found)
    }
}

/**
 * Source text to a surface AST — §6's pipeline as far as build order step 2 goes.
 *
 * Throws [MqthyCompileError] on a textual failure. Mathematical failures never come
 * through here; they are values (§5).
 */
fun parse(source: String): Program = Parser(Lexer(source).tokenize()).parseProgram()
