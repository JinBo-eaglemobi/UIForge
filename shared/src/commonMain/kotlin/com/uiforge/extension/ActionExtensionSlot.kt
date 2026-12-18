package com.uiforge.extension

class ActionExtensionSlot<Arg, Res>(
    override val slotId: String
) : ExtensionSlot<suspend (Arg) -> Res>
