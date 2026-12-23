package basics

// Завдання 1.6: оцінка тривалості сну
fun sleepQuality(hours: Double): String = when {
    hours < 6 -> "недостатньо"
    hours <= 9 -> "норма"
    else -> "забагато"
}

fun sleepDemo() {
    // Список записів сну (години)
    val sleepRecords = listOf(4.5, 6.0, 7.5, 9.0, 10.5)

    // Для кожного запису виводимо оцінку
    for (hours in sleepRecords) {
        println("Сон $hours год: ${sleepQuality(hours)}")
    }
}