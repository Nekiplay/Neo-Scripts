package com.nekiplay.neoscripts.client.features.lua.objects.misc

internal object BlockVariants {
    fun oriented(model: String) = """{"variants":{
        "facing=north":{"model":"$model"},
        "facing=east":{"model":"$model","y":90},
        "facing=south":{"model":"$model","y":180},
        "facing=west":{"model":"$model","y":270},
        "facing=up":{"model":"$model","x":270},
        "facing=down":{"model":"$model","x":90}
    }}"""

    fun stairs(model: String): String {
        val variants = mutableListOf<String>()
        for ((i, facing) in listOf("east", "south", "west", "north").withIndex()) {
            for (half in listOf("bottom", "top")) {
                for (shape in listOf("straight", "inner_left", "inner_right", "outer_left", "outer_right")) {
                    val top = half == "top"
                    val suffix = if (shape == "straight") "" else "_" + shape.substringBefore('_')
                    val offset = when {
                        top && shape.endsWith("_right") -> 90
                        !top && shape.endsWith("_left") -> -90
                        else -> 0
                    }
                    val x = if (top) 180 else 0
                    val y = (i * 90 + offset + 360) % 360
                    val key = "facing=$facing,half=$half,shape=$shape"
                    variants += """"$key":{"model":"$model$suffix","x":$x,"y":$y,"uvlock":true}"""
                }
            }
        }
        return """{"variants":{${variants.joinToString(",")}}}"""
    }
}
