package com.kuklin.manageapp.bots.channelposter.video;

import java.util.List;

/** Готовая карточка ролика для тестов. */
final class VideoCards {

    private VideoCards() {
    }

    static VideoCard buildFull() {
        return new VideoCard("Новая кола", "Coca-Cola", "все злятся", "вернули старую",
                List.of(new VideoCard.Scene("офис", "Все сошли с ума.", "Everyone lost it."),
                        new VideoCard.Scene("улица", "И вернули.", "And it came back.")),
                new VideoCard.Pack(List.of("Кола, которую вернули"), "о", "т", "тг", List.of("#кола"), "НОВАЯ?"),
                new VideoCard.Pack(List.of("The Coke that came back"), "d", "t", "tg", List.of("#coke"), "NEW?"),
                new VideoCard.Music("весело", "120", "в сцене 2", "quirky"), List.of("https://e.org"), List.of("год <1985>"));
    }
}
