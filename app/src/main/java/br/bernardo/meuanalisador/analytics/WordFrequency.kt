package br.bernardo.meuanalisador.analytics

import br.bernardo.meuanalisador.model.ChatMessage
import br.bernardo.meuanalisador.model.MessageKind
import br.bernardo.meuanalisador.model.WordCount
import java.util.Locale

data class WordFrequencyResult(
    val overall: List<WordCount>,
    val byAuthor: Map<String, List<WordCount>>,
    val bigrams: List<WordCount>
)

object WordFrequency {

    private val URL_REGEX = Regex("https?://\\S+|www\\.\\S+", RegexOption.IGNORE_CASE)
    private val NON_LETTER_REGEX = Regex("[^\\p{L}\\s]+")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val REPEATED_LAUGH_REGEX = Regex("^(k{2,}|(ha){2,}|(he){2,}|(hi){2,}|(rs){2,}|a+h+|e+h+|o+h+|u+h+|s+h+)$")

    private val STOPWORDS = setOf(
        // Português
        "que", "para", "pra", "pro", "com", "uma", "uns", "umas", "por", "mais",
        "como", "mas", "foi", "tem", "seu", "sua", "seus", "suas", "isso", "isto",
        "aqui", "tudo", "nao", "não", "sim", "voce", "você", "vcs", "ele", "ela",
        "eles", "elas", "nos", "nós", "mim", "meu", "minha", "meus", "minhas",
        "dos", "das", "nosso", "nossa", "num", "numa", "pelo", "pela", "pelos",
        "pelas", "esse", "essa", "esses", "essas", "aquele", "aquela", "este",
        "esta", "estar", "está", "estava", "estou", "estão", "estao", "era",
        "são", "sao", "ser", "sem", "sob", "sobre", "ate", "até", "quando",
        "onde", "quem", "qual", "quais", "porque", "porquê", "então", "entao",
        "também", "tambem", "muito", "muita", "muitos", "muitas", "pouco",
        "pouca", "bem", "mal", "já", "ainda", "agora", "depois", "antes",
        "hoje", "ontem", "amanhã", "amanha", "sempre", "nunca", "cada", "todo",
        "toda", "todos", "todas", "outro", "outra", "outros", "outras", "mesmo",
        "mesma", "só", "vai", "vou", "vamos", "vão", "vao", "fui", "faz",
        "fazer", "feito", "pode", "posso", "podemos", "quer", "quero", "dar",
        "deu", "ver", "vou", "tinha", "teve", "ter", "tava", "tô", "tou",
        "aqui", "ali", "lá", "nessa", "nesse", "nisso", "dela", "dele", "deles",
        "delas", "coisa", "tipo", "cara", "mano", "né", "tá", "ta", "vc", "pq",
        "tb", "tbm", "q", "eh", "cmg", "ctg", "blz", "ok", "okay", "hmm", "uhum",
        "bom", "boa", "dia", "noite", "tarde",
        // Inglês
        "the", "and", "for", "that", "with", "this", "you", "your", "are", "was",
        "were", "have", "has", "had", "not", "but", "what", "all", "can", "will",
        "just", "from", "they", "them", "their", "been", "would", "could", "should",
        "about", "there", "when", "who", "how", "why", "out", "into", "more", "some",
        "only", "also", "very", "like", "know", "get", "got", "one", "two", "yes",
        "yeah", "yep", "nope", "lol", "lmao", "omg", "idk", "tbh", "btw", "hey",
        "hello", "its", "it's", "i'm", "don't", "can't", "won't", "didn't"
    )

    fun compute(
        messages: List<ChatMessage>,
        topOverall: Int = 15,
        topPerAuthor: Int = 10,
        topBigrams: Int = 10,
        maxAuthors: Int = 6
    ): WordFrequencyResult {
        val overallCounts = mutableMapOf<String, Int>()
        val authorCounts = mutableMapOf<String, MutableMap<String, Int>>()
        val bigramCounts = mutableMapOf<String, Int>()
        val authorMessageTotals = mutableMapOf<String, Int>()

        for (msg in messages) {
            if (msg.kind != MessageKind.TEXT || msg.author == null) continue
            authorMessageTotals[msg.author] = (authorMessageTotals[msg.author] ?: 0) + 1
            val tokens = tokenize(msg.text)
            val perAuthor = authorCounts.getOrPut(msg.author) { mutableMapOf() }

            for (token in tokens) {
                overallCounts[token] = (overallCounts[token] ?: 0) + 1
                perAuthor[token] = (perAuthor[token] ?: 0) + 1
            }

            for (i in 0 until tokens.size - 1) {
                val bigram = "${tokens[i]} ${tokens[i + 1]}"
                bigramCounts[bigram] = (bigramCounts[bigram] ?: 0) + 1
            }
        }

        val topAuthors = authorMessageTotals.entries
            .sortedByDescending { it.value }
            .take(maxAuthors)
            .map { it.key }

        val byAuthor = topAuthors.associateWith { author ->
            toSortedList(authorCounts[author].orEmpty(), topPerAuthor)
        }

        return WordFrequencyResult(
            overall = toSortedList(overallCounts, topOverall),
            byAuthor = byAuthor,
            bigrams = toSortedList(bigramCounts.filterValues { it >= 2 }, topBigrams)
        )
    }

    internal fun tokenize(text: String): List<String> {
        val noUrls = text.replace(URL_REGEX, " ")
        val cleaned = noUrls
            .lowercase(Locale("pt", "BR"))
            .replace(NON_LETTER_REGEX, " ")
        return cleaned
            .split(WHITESPACE_REGEX)
            .filter { token ->
                token.length >= 3 &&
                    token !in STOPWORDS &&
                    !REPEATED_LAUGH_REGEX.matches(token)
            }
    }

    private fun toSortedList(map: Map<String, Int>, limit: Int): List<WordCount> {
        return map.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(limit)
            .map { WordCount(it.key, it.value) }
    }
}
