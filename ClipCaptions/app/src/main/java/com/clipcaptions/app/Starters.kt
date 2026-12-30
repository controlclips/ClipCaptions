package com.clipcaptions.app

/** Twenty everyday phrases to get going with before you've saved your own. Part of the app: no download. */
object Starters {

    /** The meanings are in English, so these are only offered to people reading captions in English. */
    const val TARGET = "en"

    private val english = listOf(
        "Hello, how are you?", "Nice to meet you.", "What's your name?", "My name is Sam.", "Thank you very much.",
        "You're welcome.", "I don't understand.", "Can you speak more slowly, please?", "Where is the toilet?", "How much does it cost?",
        "I would like a coffee, please.", "The bill, please.", "What time is it?", "I'm very hungry.", "I really like this song.",
        "What does that mean?", "See you tomorrow.", "I don't know.", "That's very funny.", "Let's go to the beach.",
    )

    private val phrases = mapOf(
        "es" to listOf(
            "Hola, ¿cómo estás?", "Mucho gusto.", "¿Cómo te llamas?", "Me llamo Sam.", "Muchas gracias.",
            "De nada.", "No entiendo.", "¿Puedes hablar más despacio, por favor?", "¿Dónde está el baño?", "¿Cuánto cuesta?",
            "Quisiera un café, por favor.", "La cuenta, por favor.", "¿Qué hora es?", "Tengo mucha hambre.", "Me gusta mucho esta canción.",
            "¿Qué significa eso?", "Hasta mañana.", "No lo sé.", "Eso es muy gracioso.", "Vamos a la playa.",
        ),
        "fr" to listOf(
            "Bonjour, comment ça va ?", "C'est un plaisir de te rencontrer.", "Comment tu t'appelles ?", "Je m'appelle Sam.", "Merci beaucoup.",
            "De rien.", "Je ne comprends pas.", "Tu peux parler plus lentement, s'il te plaît ?", "Où sont les toilettes ?", "Combien ça coûte ?",
            "Je voudrais un café, s'il vous plaît.", "L'addition, s'il vous plaît.", "Quelle heure est-il ?", "J'ai très faim.", "J'aime beaucoup cette chanson.",
            "Qu'est-ce que ça veut dire ?", "À demain.", "Je ne sais pas.", "C'est très drôle.", "Allons à la plage.",
        ),
        "de" to listOf(
            "Hallo, wie geht es dir?", "Freut mich, dich kennenzulernen.", "Wie heißt du?", "Ich heiße Sam.", "Vielen Dank.",
            "Gern geschehen.", "Ich verstehe nicht.", "Kannst du bitte langsamer sprechen?", "Wo ist die Toilette?", "Wie viel kostet das?",
            "Ich hätte gern einen Kaffee, bitte.", "Die Rechnung, bitte.", "Wie spät ist es?", "Ich habe großen Hunger.", "Ich mag dieses Lied sehr.",
            "Was bedeutet das?", "Bis morgen.", "Ich weiß es nicht.", "Das ist sehr lustig.", "Lass uns an den Strand gehen.",
        ),
        "it" to listOf(
            "Ciao, come stai?", "Piacere di conoscerti.", "Come ti chiami?", "Mi chiamo Sam.", "Grazie mille.",
            "Prego.", "Non capisco.", "Puoi parlare più lentamente, per favore?", "Dov'è il bagno?", "Quanto costa?",
            "Vorrei un caffè, per favore.", "Il conto, per favore.", "Che ore sono?", "Ho molta fame.", "Mi piace molto questa canzone.",
            "Che cosa significa?", "A domani.", "Non lo so.", "È molto divertente.", "Andiamo in spiaggia.",
        ),
        // Brazilian Portuguese, as most Portuguese videos are.
        "pt" to listOf(
            "Olá, tudo bem?", "Muito prazer.", "Como você se chama?", "Meu nome é Sam.", "Muito obrigado.",
            "De nada.", "Eu não entendo.", "Você pode falar mais devagar, por favor?", "Onde fica o banheiro?", "Quanto custa?",
            "Eu queria um café, por favor.", "A conta, por favor.", "Que horas são?", "Estou com muita fome.", "Gosto muito dessa música.",
            "O que isso significa?", "Até amanhã.", "Eu não sei.", "Isso é muito engraçado.", "Vamos à praia.",
        ),
    )

    val languages: List<String> = phrases.keys.toList()

    /** The phrases in [language] with their English meanings. */
    fun forLanguage(language: String): List<Pair<String, String>> = phrases[language].orEmpty().zip(english)
}
