package com.example.ntmaddon.integration;

import cpw.mods.fml.common.network.simpleimpl.IMessage;
import cpw.mods.fml.common.network.simpleimpl.IMessageHandler;
import cpw.mods.fml.common.network.simpleimpl.MessageContext;

public class DudRepairMessageHandler implements IMessageHandler<DudRepairMessage, IMessage> {
    @Override
    public IMessage onMessage(DudRepairMessage message, MessageContext context) {
        message.applyClientState();
        return null;
    }
}
