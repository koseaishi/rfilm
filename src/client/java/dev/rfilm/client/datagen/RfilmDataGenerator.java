package dev.rfilm.client.datagen;

import net.fabricmc.fabric.api.datagen.v1.DataGeneratorEntrypoint;
import net.fabricmc.fabric.api.datagen.v1.FabricDataGenerator;

public class RfilmDataGenerator implements DataGeneratorEntrypoint {
    @Override
    public void onInitializeDataGenerator(FabricDataGenerator generator) {
        FabricDataGenerator.Pack pack = generator.createPack();
        pack.addProvider(RfilmTemplateModelProvider::new);
        pack.addProvider(RfilmModelProvider::new);
        pack.addProvider(RfilmBlockLootProvider::new);
        pack.addProvider(RfilmRecipeProvider::new);
        pack.addProvider(RfilmBlockTagProvider::new);
        pack.addProvider(RfilmLanguageProvider::new);
    }
}
