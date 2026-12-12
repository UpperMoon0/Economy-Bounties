package com.nstut.economybounties.fabric.client;

import com.nstut.economybounties.network.BountyNetwork;
import net.fabricmc.api.ClientModInitializer;

public final class EconomyBountiesFabricClient implements ClientModInitializer {
    @Override public void onInitializeClient() {
        try {
            var metadata = net.fabricmc.loader.api.FabricLoader.getInstance()
                    .getModContainer("openui_mc").orElseThrow(() -> new IllegalStateException("Install OpenUI MC 0.0.20+ on the client"))
                    .getMetadata();
            if (metadata.getVersion().compareTo(net.fabricmc.loader.api.SemanticVersion.parse("0.0.20")) < 0)
                throw new IllegalStateException("Update OpenUI MC to 0.0.20+");
            BountyNetwork.registerClient();
        } catch (net.fabricmc.loader.api.VersionParsingException error) {
            throw new IllegalStateException(error);
        }
    }
}
