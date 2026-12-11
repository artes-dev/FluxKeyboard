package com.flux.foldakey.script

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.floor
import kotlin.random.Random

/**
 * Host capabilities exposed to Flux scripts.
 * Implemented both by the live IME (ImeScriptHost) and by the Compose Script Lab sandbox.
 */
interface ScriptHost {
    fun insert(text: String)
    fun replaceSelection(text: String)
    fun getSelection(): String
    fun deleteBefore(count: Int)
    fun deleteAfter(count: Int)
    fun moveCursor(delta: Int)
    fun selectAll()
    fun sendKey(keyName: String, mods: Set<String> = emptySet())
    fun switchLayer(layerName: String)
    fun getClipboard(): String
    fun setClipboard(text: String)
    fun toast(message: String)
    fun sleep(ms: Long)
    fun httpGet(url: String, headers: Map<String, String>): String
    fun httpPost(url: String, body: String, headers: Map<String, String>): String
    fun launchApp(packageName: String): Boolean
    fun openUrl(url: String): Boolean
    fun sendIntent(action: String, uri: String?, extras: Map<String, String>): Boolean
    val allowNetwork: Boolean
    val allowIntents: Boolean
}

data class ScriptExecutionResult(
    val success: Boolean,
    val returnValue: Any? = null,
    val logs: List<String> = emptyList(),
    val error: String? = null,
    val stepsExecuted: Int = 0,
    val durationMs: Long = 0L,
)

class ScriptException(message: String) : RuntimeException(message)

class FluxScriptEngine(
    private val maxSteps: Int = 5_000,
    private val timeoutMs: Long = 5_000L,
) {
    fun execute(source: String, host: ScriptHost): ScriptExecutionResult {
        val startMs = System.currentTimeMillis()
        val logs = mutableListOf<String>()
        var steps = 0

        return try {
            val tokens = Lexer(source).tokenize()
            val program = Parser(tokens).parseProgram()
            val runtime = Interpreter(
                host = host,
                logs = logs,
                maxSteps = maxSteps,
                deadlineMs = startMs + timeoutMs,
            )
            val result = runtime.run(program)
            steps = runtime.steps
            ScriptExecutionResult(
                success = true,
                returnValue = result,
                logs = logs,
                stepsExecuted = steps,
                durationMs = System.currentTimeMillis() - startMs,
            )
        } catch (e: ScriptException) {
            ScriptExecutionResult(
                success = false,
                logs = logs,
                error = e.message ?: "Script execution error",
                stepsExecuted = steps,
                durationMs = System.currentTimeMillis() - startMs,
            )
        } catch (e: Exception) {
            ScriptExecutionResult(
                success = false,
                logs = logs,
                error = "${e.javaClass.simpleName}: ${e.message}",
                stepsExecuted = steps,
                durationMs = System.currentTimeMillis() - startMs,
            )
        }
    }

    // ---- LEXER ----

    private enum class TokenType {
        LET, FN, IF, ELSE, WHILE, FOR, IN, RETURN, TRUE, FALSE, NULL,
        IDENT, NUMBER, STRING,
        LPAREN, RPAREN, LBRACE, RBRACE, LBRACKET, RBRACKET,
        COMMA, SEMI, COLON,
        PLUS, MINUS, STAR, SLASH, PERCENT,
        ASSIGN, EQ, NEQ, LT, LTE, GT, GTE,
        AND, OR, NOT,
        EOF,
    }

    private data class Token(val type: TokenType, val lexeme: String, val line: Int)

    private class Lexer(private val src: String) {
        private var pos = 0
        private var line = 1

        fun tokenize(): List<Token> {
            val out = ArrayList<Token>()
            while (pos < src.length) {
                val c = src[pos]
                when {
                    c == '\n' -> { line++; pos++ }
                    c.isWhitespace() -> pos++
                    c == '/' && peek(1) == '/' -> {
                        while (pos < src.length && src[pos] != '\n') pos++
                    }
                    c == '"' || c == '\'' -> out.add(readString(c))
                    c.isDigit() -> out.add(readNumber())
                    c.isLetter() || c == '_' -> out.add(readIdent())
                    else -> out.add(readPunct(c))
                }
            }
            out.add(Token(TokenType.EOF, "", line))
            return out
        }

        private fun peek(offset: Int = 0): Char =
            if (pos + offset < src.length) src[pos + offset] else '\u0000'

        private fun readString(quote: Char): Token {
            val startLine = line
            pos++ // skip opening quote
            val sb = StringBuilder()
            while (pos < src.length && src[pos] != quote) {
                val ch = src[pos++]
                if (ch == '\\' && pos < src.length) {
                    when (val esc = src[pos++]) {
                        'n' -> sb.append('\n')
                        't' -> sb.append('\t')
                        'r' -> sb.append('\r')
                        '\\' -> sb.append('\\')
                        '"' -> sb.append('"')
                        '\'' -> sb.append('\'')
                        else -> sb.append(esc)
                    }
                } else {
                    if (ch == '\n') line++
                    sb.append(ch)
                }
            }
            if (pos >= src.length) {
                throw ScriptException("Unterminated string literal at line $startLine")
            }
            pos++ // skip closing quote
            return Token(TokenType.STRING, sb.toString(), startLine)
        }

        private fun readNumber(): Token {
            val start = pos
            while (pos < src.length && src[pos].isDigit()) pos++
            if (pos < src.length && src[pos] == '.' && peek(1).isDigit()) {
                pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            return Token(TokenType.NUMBER, src.substring(start, pos), line)
        }

        private fun readIdent(): Token {
            val start = pos
            while (pos < src.length && (src[pos].isLetterOrDigit() || src[pos] == '_')) pos++
            val text = src.substring(start, pos)
            val type = when (text) {
                "let", "var", "const" -> TokenType.LET
                "fn", "function" -> TokenType.FN
                "if" -> TokenType.IF
                "else" -> TokenType.ELSE
                "while" -> TokenType.WHILE
                "for" -> TokenType.FOR
                "in" -> TokenType.IN
                "return" -> TokenType.RETURN
                "true" -> TokenType.TRUE
                "false" -> TokenType.FALSE
                "null" -> TokenType.NULL
                else -> TokenType.IDENT
            }
            return Token(type, text, line)
        }

        private fun readPunct(c: Char): Token {
            pos++
            return when (c) {
                '(' -> Token(TokenType.LPAREN, "(", line)
                ')' -> Token(TokenType.RPAREN, ")", line)
                '{' -> Token(TokenType.LBRACE, "{", line)
                '}' -> Token(TokenType.RBRACE, "}", line)
                '[' -> Token(TokenType.LBRACKET, "[", line)
                ']' -> Token(TokenType.RBRACKET, "]", line)
                ',' -> Token(TokenType.COMMA, ",", line)
                ';' -> Token(TokenType.SEMI, ";", line)
                ':' -> Token(TokenType.COLON, ":", line)
                '+' -> Token(TokenType.PLUS, "+", line)
                '-' -> Token(TokenType.MINUS, "-", line)
                '*' -> Token(TokenType.STAR, "*", line)
                '/' -> Token(TokenType.SLASH, "/", line)
                '%' -> Token(TokenType.PERCENT, "%", line)
                '=' -> if (peek() == '=') { pos++; Token(TokenType.EQ, "==", line) } else Token(TokenType.ASSIGN, "=", line)
                '!' -> if (peek() == '=') { pos++; Token(TokenType.NEQ, "!=", line) } else Token(TokenType.NOT, "!", line)
                '<' -> if (peek() == '=') { pos++; Token(TokenType.LTE, "<=", line) } else Token(TokenType.LT, "<", line)
                '>' -> if (peek() == '=') { pos++; Token(TokenType.GTE, ">=", line) } else Token(TokenType.GT, ">", line)
                '&' -> if (peek() == '&') { pos++; Token(TokenType.AND, "&&", line) } else throw ScriptException("Unexpected '&' at line $line")
                '|' -> if (peek() == '|') { pos++; Token(TokenType.OR, "||", line) } else throw ScriptException("Unexpected '|' at line $line")
                else -> throw ScriptException("Unexpected character '$c' at line $line")
            }
        }
    }

    // ---- AST ----

    private sealed class Stmt {
        data class Let(val name: String, val expr: Expr) : Stmt()
        data class Assign(val name: String, val expr: Expr) : Stmt()
        data class ExprStmt(val expr: Expr) : Stmt()
        data class Block(val statements: List<Stmt>) : Stmt()
        data class If(val cond: Expr, val thenBranch: Stmt, val elseBranch: Stmt?) : Stmt()
        data class While(val cond: Expr, val body: Stmt) : Stmt()
        data class ForIn(val varName: String, val iterable: Expr, val body: Stmt) : Stmt()
        data class FnDecl(val name: String, val params: List<String>, val body: Block) : Stmt()
        data class Return(val expr: Expr?) : Stmt()
    }

    private sealed class Expr {
        data class Literal(val value: Any?) : Expr()
        data class Var(val name: String) : Expr()
        data class Unary(val op: TokenType, val operand: Expr) : Expr()
        data class Binary(val left: Expr, val op: TokenType, val right: Expr) : Expr()
        data class Call(val name: String, val args: List<Expr>) : Expr()
        data class ListLit(val items: List<Expr>) : Expr()
        data class MapLit(val entries: List<Pair<Expr, Expr>>) : Expr()
        data class Index(val target: Expr, val index: Expr) : Expr()
    }

    // ---- PARSER ----

    private class Parser(private val tokens: List<Token>) {
        private var pos = 0

        fun parseProgram(): List<Stmt> {
            val stmts = ArrayList<Stmt>()
            while (!check(TokenType.EOF)) {
                stmts.add(parseStmt())
            }
            return stmts
        }

        private fun parseStmt(): Stmt = when (peek().type) {
            TokenType.LET -> parseLet()
            TokenType.FN -> parseFnDecl()
            TokenType.IF -> parseIf()
            TokenType.WHILE -> parseWhile()
            TokenType.FOR -> parseForIn()
            TokenType.RETURN -> parseReturn()
            TokenType.LBRACE -> parseBlock()
            else -> {
                if (check(TokenType.IDENT) && peek(1).type == TokenType.ASSIGN) {
                    val name = advance().lexeme
                    advance() // '='
                    val expr = parseExpr()
                    match(TokenType.SEMI)
                    Stmt.Assign(name, expr)
                } else {
                    val expr = parseExpr()
                    match(TokenType.SEMI)
                    Stmt.ExprStmt(expr)
                }
            }
        }

        private fun parseLet(): Stmt {
            advance() // let
            val name = expect(TokenType.IDENT, "Expected variable name after 'let'").lexeme
            expect(TokenType.ASSIGN, "Expected '=' in variable declaration")
            val expr = parseExpr()
            match(TokenType.SEMI)
            return Stmt.Let(name, expr)
        }

        private fun parseFnDecl(): Stmt {
            advance() // fn
            val name = expect(TokenType.IDENT, "Expected function name").lexeme
            expect(TokenType.LPAREN, "Expected '(' after function name")
            val params = ArrayList<String>()
            if (!check(TokenType.RPAREN)) {
                do {
                    params.add(expect(TokenType.IDENT, "Expected parameter name").lexeme)
                } while (match(TokenType.COMMA))
            }
            expect(TokenType.RPAREN, "Expected ')' after parameters")
            val body = parseBlock()
            return Stmt.FnDecl(name, params, body)
        }

        private fun parseIf(): Stmt {
            advance() // if
            expect(TokenType.LPAREN, "Expected '(' after 'if'")
            val cond = parseExpr()
            expect(TokenType.RPAREN, "Expected ')' after condition")
            val thenBranch = parseStmt()
            val elseBranch = if (match(TokenType.ELSE)) parseStmt() else null
            return Stmt.If(cond, thenBranch, elseBranch)
        }

        private fun parseWhile(): Stmt {
            advance() // while
            expect(TokenType.LPAREN, "Expected '(' after 'while'")
            val cond = parseExpr()
            expect(TokenType.RPAREN, "Expected ')' after while condition")
            val body = parseStmt()
            return Stmt.While(cond, body)
        }

        private fun parseForIn(): Stmt {
            advance() // for
            expect(TokenType.LPAREN, "Expected '(' after 'for'")
            val varName = expect(TokenType.IDENT, "Expected loop variable name").lexeme
            expect(TokenType.IN, "Expected 'in' in for loop")
            val iterable = parseExpr()
            expect(TokenType.RPAREN, "Expected ')' after for iterable")
            val body = parseStmt()
            return Stmt.ForIn(varName, iterable, body)
        }

        private fun parseReturn(): Stmt {
            advance() // return
            val expr = if (!check(TokenType.SEMI) && !check(TokenType.RBRACE) && !check(TokenType.EOF)) {
                parseExpr()
            } else {
                null
            }
            match(TokenType.SEMI)
            return Stmt.Return(expr)
        }

        private fun parseBlock(): Stmt.Block {
            expect(TokenType.LBRACE, "Expected '{'")
            val stmts = ArrayList<Stmt>()
            while (!check(TokenType.RBRACE) && !check(TokenType.EOF)) {
                stmts.add(parseStmt())
            }
            expect(TokenType.RBRACE, "Expected '}'")
            return Stmt.Block(stmts)
        }

        private fun parseExpr(): Expr = parseOr()

        private fun parseOr(): Expr {
            var expr = parseAnd()
            while (match(TokenType.OR)) {
                expr = Expr.Binary(expr, TokenType.OR, parseAnd())
            }
            return expr
        }

        private fun parseAnd(): Expr {
            var expr = parseEquality()
            while (match(TokenType.AND)) {
                expr = Expr.Binary(expr, TokenType.AND, parseEquality())
            }
            return expr
        }

        private fun parseEquality(): Expr {
            var expr = parseComparison()
            while (check(TokenType.EQ) || check(TokenType.NEQ)) {
                val op = advance().type
                expr = Expr.Binary(expr, op, parseComparison())
            }
            return expr
        }

        private fun parseComparison(): Expr {
            var expr = parseTerm()
            while (check(TokenType.LT) || check(TokenType.LTE) || check(TokenType.GT) || check(TokenType.GTE)) {
                val op = advance().type
                expr = Expr.Binary(expr, op, parseTerm())
            }
            return expr
        }

        private fun parseTerm(): Expr {
            var expr = parseFactor()
            while (check(TokenType.PLUS) || check(TokenType.MINUS)) {
                val op = advance().type
                expr = Expr.Binary(expr, op, parseFactor())
            }
            return expr
        }

        private fun parseFactor(): Expr {
            var expr = parseUnary()
            while (check(TokenType.STAR) || check(TokenType.SLASH) || check(TokenType.PERCENT)) {
                val op = advance().type
                expr = Expr.Binary(expr, op, parseUnary())
            }
            return expr
        }

        private fun parseUnary(): Expr {
            if (check(TokenType.NOT) || check(TokenType.MINUS)) {
                val op = advance().type
                return Expr.Unary(op, parseUnary())
            }
            return parsePostfix()
        }

        private fun parsePostfix(): Expr {
            var expr = parsePrimary()
            while (match(TokenType.LBRACKET)) {
                val index = parseExpr()
                expect(TokenType.RBRACKET, "Expected ']'")
                expr = Expr.Index(expr, index)
            }
            return expr
        }

        private fun parsePrimary(): Expr {
            val tok = peek()
            return when (tok.type) {
                TokenType.NUMBER -> {
                    advance()
                    Expr.Literal(tok.lexeme.toDouble())
                }
                TokenType.STRING -> {
                    advance()
                    Expr.Literal(tok.lexeme)
                }
                TokenType.TRUE -> { advance(); Expr.Literal(true) }
                TokenType.FALSE -> { advance(); Expr.Literal(false) }
                TokenType.NULL -> { advance(); Expr.Literal(null) }
                TokenType.LPAREN -> {
                    advance()
                    val inner = parseExpr()
                    expect(TokenType.RPAREN, "Expected ')'")
                    inner
                }
                TokenType.LBRACKET -> {
                    advance()
                    val items = ArrayList<Expr>()
                    if (!check(TokenType.RBRACKET)) {
                        do {
                            items.add(parseExpr())
                        } while (match(TokenType.COMMA))
                    }
                    expect(TokenType.RBRACKET, "Expected ']'")
                    Expr.ListLit(items)
                }
                TokenType.LBRACE -> {
                    advance()
                    val entries = ArrayList<Pair<Expr, Expr>>()
                    if (!check(TokenType.RBRACE)) {
                        do {
                            val key = parseExpr()
                            expect(TokenType.COLON, "Expected ':' in map literal")
                            val value = parseExpr()
                            entries.add(key to value)
                        } while (match(TokenType.COMMA))
                    }
                    expect(TokenType.RBRACE, "Expected '}'")
                    Expr.MapLit(entries)
                }
                TokenType.IDENT -> {
                    val name = advance().lexeme
                    if (match(TokenType.LPAREN)) {
                        val args = ArrayList<Expr>()
                        if (!check(TokenType.RPAREN)) {
                            do {
                                args.add(parseExpr())
                            } while (match(TokenType.COMMA))
                        }
                        expect(TokenType.RPAREN, "Expected ')' after arguments")
                        Expr.Call(name, args)
                    } else {
                        Expr.Var(name)
                    }
                }
                else -> throw ScriptException("Unexpected token '${tok.lexeme}' at line ${tok.line}")
            }
        }

        private fun peek(offset: Int = 0): Token =
            tokens.getOrElse(pos + offset) { tokens.last() }

        private fun check(type: TokenType): Boolean = peek().type == type

        private fun advance(): Token = tokens[pos++]

        private fun match(type: TokenType): Boolean {
            if (check(type)) {
                pos++
                return true
            }
            return false
        }

        private fun expect(type: TokenType, message: String): Token {
            if (check(type)) return advance()
            throw ScriptException("$message (got '${peek().lexeme}' at line ${peek().line})")
        }
    }

    // ---- INTERPRETER ----

    private class ReturnSignal(val value: Any?) : RuntimeException()

    private class Env(private val parent: Env? = null) {
        private val vars = HashMap<String, Any?>()

        fun define(name: String, value: Any?) {
            vars[name] = value
        }

        fun assign(name: String, value: Any?) {
            if (vars.containsKey(name)) {
                vars[name] = value
                return
            }
            if (parent != null) {
                parent.assign(name, value)
                return
            }
            vars[name] = value
        }

        fun get(name: String): Any? {
            if (vars.containsKey(name)) return vars[name]
            if (parent != null) return parent.get(name)
            throw ScriptException("Undefined variable '$name'")
        }
    }

    private class Interpreter(
        private val host: ScriptHost,
        private val logs: MutableList<String>,
        private val maxSteps: Int,
        private val deadlineMs: Long,
    ) {
        var steps: Int = 0
        private val globalEnv = Env()
        private val functions = HashMap<String, Stmt.FnDecl>()

        fun run(statements: List<Stmt>): Any? {
            var last: Any? = null
            try {
                for (stmt in statements) {
                    last = execStmt(stmt, globalEnv)
                }
            } catch (ret: ReturnSignal) {
                return ret.value
            }
            return last
        }

        private fun tick() {
            steps++
            if (steps > maxSteps) {
                throw ScriptException("Script exceeded max execution steps ($maxSteps)")
            }
            if (steps % 64 == 0 && System.currentTimeMillis() > deadlineMs) {
                throw ScriptException("Script execution timed out")
            }
        }

        private fun execStmt(stmt: Stmt, env: Env): Any? {
            tick()
            return when (stmt) {
                is Stmt.Let -> {
                    val v = evalExpr(stmt.expr, env)
                    env.define(stmt.name, v)
                    v
                }
                is Stmt.Assign -> {
                    val v = evalExpr(stmt.expr, env)
                    env.assign(stmt.name, v)
                    v
                }
                is Stmt.ExprStmt -> evalExpr(stmt.expr, env)
                is Stmt.Block -> {
                    val child = Env(env)
                    var last: Any? = null
                    for (s in stmt.statements) {
                        last = execStmt(s, child)
                    }
                    last
                }
                is Stmt.If -> {
                    if (isTruthy(evalExpr(stmt.cond, env))) {
                        execStmt(stmt.thenBranch, env)
                    } else if (stmt.elseBranch != null) {
                        execStmt(stmt.elseBranch, env)
                    } else {
                        null
                    }
                }
                is Stmt.While -> {
                    while (isTruthy(evalExpr(stmt.cond, env))) {
                        execStmt(stmt.body, env)
                    }
                    null
                }
                is Stmt.ForIn -> {
                    val iter = evalExpr(stmt.iterable, env)
                    val list = when (iter) {
                        is List<*> -> iter
                        is String -> iter.map { it.toString() }
                        else -> throw ScriptException("'for..in' requires a list or string")
                    }
                    for (item in list) {
                        val loopEnv = Env(env)
                        loopEnv.define(stmt.varName, item)
                        execStmt(stmt.body, loopEnv)
                    }
                    null
                }
                is Stmt.FnDecl -> {
                    functions[stmt.name] = stmt
                    null
                }
                is Stmt.Return -> {
                    throw ReturnSignal(stmt.expr?.let { evalExpr(it, env) })
                }
            }
        }

        private fun evalExpr(expr: Expr, env: Env): Any? {
            tick()
            return when (expr) {
                is Expr.Literal -> expr.value
                is Expr.Var -> env.get(expr.name)
                is Expr.ListLit -> expr.items.map { evalExpr(it, env) }
                is Expr.MapLit -> {
                    val map = LinkedHashMap<String, Any?>()
                    for ((k, v) in expr.entries) {
                        map[asString(evalExpr(k, env))] = evalExpr(v, env)
                    }
                    map
                }
                is Expr.Index -> {
                    val target = evalExpr(expr.target, env)
                    val idx = evalExpr(expr.index, env)
                    when (target) {
                        is List<*> -> target.getOrNull(asInt(idx))
                        is Map<*, *> -> target[asString(idx)]
                        is String -> target.getOrNull(asInt(idx))?.toString()
                        else -> throw ScriptException("Cannot index value of type ${target?.javaClass?.simpleName}")
                    }
                }
                is Expr.Unary -> {
                    val v = evalExpr(expr.operand, env)
                    when (expr.op) {
                        TokenType.NOT -> !isTruthy(v)
                        TokenType.MINUS -> -asNumber(v)
                        else -> throw ScriptException("Unknown unary operator")
                    }
                }
                is Expr.Binary -> evalBinary(expr, env)
                is Expr.Call -> {
                    val args = expr.args.map { evalExpr(it, env) }
                    callFunction(expr.name, args)
                }
            }
        }

        private fun evalBinary(expr: Expr.Binary, env: Env): Any? {
            if (expr.op == TokenType.AND) {
                val left = evalExpr(expr.left, env)
                return if (!isTruthy(left)) false else isTruthy(evalExpr(expr.right, env))
            }
            if (expr.op == TokenType.OR) {
                val left = evalExpr(expr.left, env)
                return if (isTruthy(left)) true else isTruthy(evalExpr(expr.right, env))
            }

            val left = evalExpr(expr.left, env)
            val right = evalExpr(expr.right, env)
            return when (expr.op) {
                TokenType.PLUS -> if (left is String || right is String) {
                    asString(left) + asString(right)
                } else {
                    asNumber(left) + asNumber(right)
                }
                TokenType.MINUS -> asNumber(left) - asNumber(right)
                TokenType.STAR -> asNumber(left) * asNumber(right)
                TokenType.SLASH -> {
                    val denom = asNumber(right)
                    if (denom == 0.0) throw ScriptException("Division by zero")
                    asNumber(left) / denom
                }
                TokenType.PERCENT -> asNumber(left) % asNumber(right)
                TokenType.EQ -> valuesEqual(left, right)
                TokenType.NEQ -> !valuesEqual(left, right)
                TokenType.LT -> asNumber(left) < asNumber(right)
                TokenType.LTE -> asNumber(left) <= asNumber(right)
                TokenType.GT -> asNumber(left) > asNumber(right)
                TokenType.GTE -> asNumber(left) >= asNumber(right)
                else -> throw ScriptException("Unsupported binary operator ${expr.op}")
            }
        }

        private fun callFunction(name: String, args: List<Any?>): Any? {
            functions[name]?.let { fn ->
                val fnEnv = Env(globalEnv)
                fn.params.forEachIndexed { idx, param ->
                    fnEnv.define(param, args.getOrNull(idx))
                }
                return try {
                    execStmt(fn.body, fnEnv)
                } catch (ret: ReturnSignal) {
                    ret.value
                }
            }

            return when (name) {
                // Editor APIs
                "insert" -> { host.insert(asString(args.getOrNull(0))); null }
                "replaceSelection" -> { host.replaceSelection(asString(args.getOrNull(0))); null }
                "getSelection" -> host.getSelection()
                "deleteBefore" -> { host.deleteBefore(asInt(args.getOrNull(0) ?: 1)); null }
                "deleteAfter" -> { host.deleteAfter(asInt(args.getOrNull(0) ?: 1)); null }
                "moveCursor" -> { host.moveCursor(asInt(args.getOrNull(0) ?: 0)); null }
                "selectAll" -> { host.selectAll(); null }
                "key" -> { host.sendKey(asString(args.getOrNull(0))); null }
                "combo" -> {
                    val mods = asString(args.getOrNull(0))
                        .split("+", ",", " ")
                        .map { it.trim().lowercase(Locale.US) }
                        .filter { it.isNotEmpty() }
                        .toSet()
                    host.sendKey(asString(args.getOrNull(1)), mods)
                    null
                }
                "switchLayer" -> { host.switchLayer(asString(args.getOrNull(0))); null }

                // Clipboard
                "getClipboard" -> host.getClipboard()
                "setClipboard" -> { host.setClipboard(asString(args.getOrNull(0))); null }

                // Strings & Collections
                "len" -> when (val x = args.getOrNull(0)) {
                    is String -> x.length.toDouble()
                    is List<*> -> x.size.toDouble()
                    is Map<*, *> -> x.size.toDouble()
                    else -> 0.0
                }
                "upper" -> asString(args.getOrNull(0)).uppercase(Locale.US)
                "lower" -> asString(args.getOrNull(0)).lowercase(Locale.US)
                "title" -> asString(args.getOrNull(0))
                    .lowercase(Locale.US)
                    .split(" ")
                    .joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } }
                "trim" -> asString(args.getOrNull(0)).trim()
                "replace" -> asString(args.getOrNull(0))
                    .replace(asString(args.getOrNull(1)), asString(args.getOrNull(2)))
                "regexReplace" -> Regex(asString(args.getOrNull(1)))
                    .replace(asString(args.getOrNull(0)), asString(args.getOrNull(2)))
                "split" -> asString(args.getOrNull(0)).split(asString(args.getOrNull(1)))
                "join" -> {
                    val list = args.getOrNull(0) as? List<*> ?: emptyList<Any?>()
                    val delim = asString(args.getOrNull(1))
                    list.joinToString(delim) { asString(it) }
                }
                "substr" -> {
                    val s = asString(args.getOrNull(0))
                    val start = asInt(args.getOrNull(1) ?: 0).coerceIn(0, s.length)
                    val end = if (args.size >= 3) asInt(args[2]).coerceIn(start, s.length) else s.length
                    s.substring(start, end)
                }
                "contains" -> asString(args.getOrNull(0)).contains(asString(args.getOrNull(1)))
                "startsWith" -> asString(args.getOrNull(0)).startsWith(asString(args.getOrNull(1)))
                "endsWith" -> asString(args.getOrNull(0)).endsWith(asString(args.getOrNull(1)))
                "str" -> asString(args.getOrNull(0))
                "num" -> asNumber(args.getOrNull(0))

                // Utilities & Logging
                "now" -> {
                    val fmt = asString(args.getOrNull(0)).ifBlank { "yyyy-MM-dd'T'HH:mm:ss" }
                    SimpleDateFormat(fmt, Locale.US).format(Date())
                }
                "uuid" -> UUID.randomUUID().toString()
                "randInt" -> {
                    val min = asInt(args.getOrNull(0) ?: 0)
                    val max = asInt(args.getOrNull(1) ?: 100)
                    if (max <= min) min.toDouble() else Random.nextInt(min, max + 1).toDouble()
                }
                "toast", "log" -> {
                    val msg = asString(args.getOrNull(0))
                    logs.add(msg)
                    host.toast(msg)
                    null
                }
                "sleep" -> {
                    val ms = asInt(args.getOrNull(0) ?: 0).coerceIn(0, 1500).toLong()
                    host.sleep(ms)
                    null
                }

                // Network Webhooks
                "httpGet" -> {
                    if (!host.allowNetwork) throw ScriptException("Network calls in scripts are disabled in settings")
                    val url = asString(args.getOrNull(0))
                    val headers = toStringMap(args.getOrNull(1))
                    host.httpGet(url, headers)
                }
                "httpPost" -> {
                    if (!host.allowNetwork) throw ScriptException("Network calls in scripts are disabled in settings")
                    val url = asString(args.getOrNull(0))
                    val body = asString(args.getOrNull(1))
                    val headers = toStringMap(args.getOrNull(2))
                    host.httpPost(url, body, headers)
                }

                // Android Intents
                "launchApp" -> {
                    if (!host.allowIntents) throw ScriptException("Android Intents in scripts are disabled in settings")
                    host.launchApp(asString(args.getOrNull(0)))
                }
                "openUrl" -> {
                    if (!host.allowIntents) throw ScriptException("Android Intents in scripts are disabled in settings")
                    host.openUrl(asString(args.getOrNull(0)))
                }
                "sendIntent" -> {
                    if (!host.allowIntents) throw ScriptException("Android Intents in scripts are disabled in settings")
                    val action = asString(args.getOrNull(0))
                    val uri = args.getOrNull(1)?.let { asString(it).ifBlank { null } }
                    val extras = toStringMap(args.getOrNull(2))
                    host.sendIntent(action, uri, extras)
                }

                else -> throw ScriptException("Unknown function '$name'")
            }
        }

        private fun toStringMap(raw: Any?): Map<String, String> {
            val map = raw as? Map<*, *> ?: return emptyMap()
            return map.entries.associate { asString(it.key) to asString(it.value) }
        }

        private fun isTruthy(v: Any?): Boolean = when (v) {
            null -> false
            is Boolean -> v
            is Double -> v != 0.0
            is String -> v.isNotEmpty()
            is List<*> -> v.isNotEmpty()
            is Map<*, *> -> v.isNotEmpty()
            else -> true
        }

        private fun valuesEqual(a: Any?, b: Any?): Boolean = when {
            a == null && b == null -> true
            a is Double && b is Double -> a == b
            else -> a == b
        }

        private fun asNumber(v: Any?): Double = when (v) {
            is Double -> v
            is Int -> v.toDouble()
            is Long -> v.toDouble()
            is String -> v.toDoubleOrNull() ?: throw ScriptException("Cannot convert '$v' to number")
            is Boolean -> if (v) 1.0 else 0.0
            else -> 0.0
        }

        private fun asInt(v: Any?): Int = asNumber(v).toInt()

        private fun asString(v: Any?): String = when (v) {
            null -> ""
            is Double -> if (floor(v) == v) v.toLong().toString() else v.toString()
            else -> v.toString()
        }
    }
}
