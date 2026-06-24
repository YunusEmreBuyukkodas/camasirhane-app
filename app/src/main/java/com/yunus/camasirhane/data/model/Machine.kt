package com.yunus.camasirhane.data.model

enum class MachineType {
    WASHING, DRYING
}

data class Machine(
    val id: Int = 0,
    val name: String = "",
    val floor: String = "",
    val type: MachineType = MachineType.WASHING
) {
    companion object {
        val ALL_MACHINES = (1..16).map { 
            Machine(it, "Yıkama $it", "", MachineType.WASHING) 
        } + (17..32).map { 
            Machine(it, "Kurutma ${it - 16}", "", MachineType.DRYING) 
        }

        fun getById(id: Int): Machine? = ALL_MACHINES.find { it.id == id }
    }
}
