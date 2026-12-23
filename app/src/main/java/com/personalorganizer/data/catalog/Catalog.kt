package com.personalorganizer.data.catalog

import com.personalorganizer.domain.model.CategoryConfig
import com.personalorganizer.domain.model.Frequency
import com.personalorganizer.domain.model.GoalDirection

enum class CatalogGroup(val label: String) {
    BODY("Corpo"),
    MIND("Mente"),
    ROUTINE("Rotina"),
}

data class CategoryTemplate(
    val key: String,
    val group: CatalogGroup,
    val name: String,
    val emoji: String,
    val colorIndex: Int,
    val prompt: String,
    val config: CategoryConfig,
    val frequency: Frequency = Frequency.Daily,
    val noteLabel: String? = null,
)

const val YES_NO_NOTE_MAX_CHARS = 280

const val DAY_SUMMARY_KEY = "resumo"

object Catalog {
    val all: List<CategoryTemplate> = listOf(
        CategoryTemplate(
            key = "agua",
            group = CatalogGroup.BODY,
            name = "Água",
            emoji = "💧",
            colorIndex = 1,
            prompt = "Quanto de água você bebeu hoje?",
            config = CategoryConfig.Number("ml", 2000.0, GoalDirection.AT_LEAST, listOf(250.0, 500.0)),
        ),
        CategoryTemplate(
            key = "exercicio",
            group = CatalogGroup.BODY,
            name = "Exercício",
            emoji = "🏃",
            colorIndex = 2,
            prompt = "Fez exercício hoje?",
            config = CategoryConfig.YesDetail(
                optionsLabel = "O quê?",
                options = listOf("Caminhada", "Corrida", "Academia", "Bike", "Outro"),
                numberLabel = "Quanto tempo?",
                numberUnit = "min",
                numberChoices = listOf(15, 30, 45, 60),
            ),
        ),
        CategoryTemplate(
            key = "sono",
            group = CatalogGroup.BODY,
            name = "Sono",
            emoji = "😴",
            colorIndex = 3,
            prompt = "Quantas horas você dormiu?",
            config = CategoryConfig.Number("h", 7.0, GoalDirection.AT_LEAST, emptyList()),
        ),
        CategoryTemplate(
            key = "alimentacao",
            group = CatalogGroup.BODY,
            name = "Alimentação",
            emoji = "🥗",
            colorIndex = 2,
            prompt = "Comeu bem hoje?",
            config = CategoryConfig.YesNo,
            noteLabel = "Cardápio do dia",
        ),
        CategoryTemplate(
            key = "passos",
            group = CatalogGroup.BODY,
            name = "Passos",
            emoji = "👣",
            colorIndex = 7,
            prompt = "Quantos passos você deu hoje?",
            config = CategoryConfig.Number("passos", 8000.0, GoalDirection.AT_LEAST, emptyList()),
        ),
        CategoryTemplate(
            key = "sem_alcool",
            group = CatalogGroup.BODY,
            name = "Sem álcool",
            emoji = "🚫",
            colorIndex = 4,
            prompt = "Ficou sem álcool hoje?",
            config = CategoryConfig.YesNo,
        ),
        CategoryTemplate(
            key = "remedios",
            group = CatalogGroup.BODY,
            name = "Remédios",
            emoji = "💊",
            colorIndex = 4,
            prompt = "Tomou seus remédios?",
            config = CategoryConfig.YesNo,
        ),
        CategoryTemplate(
            key = "humor",
            group = CatalogGroup.MIND,
            name = "Humor",
            emoji = "🙂",
            colorIndex = 6,
            prompt = "Como você se sentiu hoje?",
            config = CategoryConfig.Scale(listOf("Péssimo", "Ruim", "Normal", "Bem", "Ótimo")),
        ),
        CategoryTemplate(
            key = "energia",
            group = CatalogGroup.MIND,
            name = "Energia",
            emoji = "⚡",
            colorIndex = 6,
            prompt = "Como estava sua energia hoje?",
            config = CategoryConfig.Scale(listOf("Muito baixa", "Baixa", "Normal", "Alta", "Muito alta")),
        ),
        CategoryTemplate(
            key = "meditacao",
            group = CatalogGroup.MIND,
            name = "Meditação",
            emoji = "🧘",
            colorIndex = 5,
            prompt = "Quantos minutos meditou?",
            config = CategoryConfig.Number("min", 10.0, GoalDirection.AT_LEAST, listOf(5.0, 10.0)),
        ),
        CategoryTemplate(
            key = "leitura",
            group = CatalogGroup.MIND,
            name = "Leitura",
            emoji = "📖",
            colorIndex = 0,
            prompt = "Quantas páginas leu?",
            config = CategoryConfig.Number("páginas", 10.0, GoalDirection.AT_LEAST, listOf(5.0, 10.0)),
        ),
        CategoryTemplate(
            key = "estudo",
            group = CatalogGroup.MIND,
            name = "Estudo",
            emoji = "🎓",
            colorIndex = 5,
            prompt = "Quantos minutos estudou?",
            config = CategoryConfig.Number("min", 30.0, GoalDirection.AT_LEAST, listOf(15.0, 30.0)),
        ),
        CategoryTemplate(
            key = "gratidao",
            group = CatalogGroup.MIND,
            name = "Gratidão",
            emoji = "🙏",
            colorIndex = 6,
            prompt = "Pelo que você é grato hoje?",
            config = CategoryConfig.Text(140),
        ),
        CategoryTemplate(
            key = "acordar_cedo",
            group = CatalogGroup.ROUTINE,
            name = "Acordar cedo",
            emoji = "⏰",
            colorIndex = 0,
            prompt = "Acordou cedo hoje?",
            config = CategoryConfig.YesNo,
        ),
        CategoryTemplate(
            key = "tempo_tela",
            group = CatalogGroup.ROUTINE,
            name = "Tempo de tela",
            emoji = "📱",
            colorIndex = 4,
            prompt = "Quantas horas de tela hoje?",
            config = CategoryConfig.Number("h", 3.0, GoalDirection.AT_MOST, listOf(0.5, 1.0)),
        ),
        CategoryTemplate(
            key = "ar_livre",
            group = CatalogGroup.ROUTINE,
            name = "Ar livre",
            emoji = "🌳",
            colorIndex = 2,
            prompt = "Passou um tempo ao ar livre?",
            config = CategoryConfig.YesNo,
        ),
        CategoryTemplate(
            key = "social",
            group = CatalogGroup.ROUTINE,
            name = "Social",
            emoji = "👥",
            colorIndex = 5,
            prompt = "Encontrou ou falou com alguém?",
            config = CategoryConfig.YesNo,
            noteLabel = "Com quem?",
        ),
        CategoryTemplate(
            key = "gastos",
            group = CatalogGroup.ROUTINE,
            name = "Gastos",
            emoji = "💸",
            colorIndex = 7,
            prompt = "Gastou só com o necessário?",
            config = CategoryConfig.YesNo,
            noteLabel = "Com o quê?",
        ),
        CategoryTemplate(
            key = "resumo",
            group = CatalogGroup.ROUTINE,
            name = "Resumo do dia",
            emoji = "✎",
            colorIndex = 3,
            prompt = "Resuma o dia em uma frase",
            config = CategoryConfig.Text(140),
        ),
    )

    val defaultSelection: Set<String> = setOf("humor", "resumo", "agua", "exercicio")

    private val byKeyMap: Map<String, CategoryTemplate> = all.associateBy { it.key }

    fun byKey(key: String): CategoryTemplate? = byKeyMap[key]

    fun noteLabelFor(catalogKey: String?): String? = catalogKey?.let { byKeyMap[it]?.noteLabel }
}
