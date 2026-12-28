package com.kuklin.manageapp.bots.channelposter.video;

import com.kuklin.manageapp.bots.caloriebot.referral.*;
import com.kuklin.manageapp.bots.caloriebot.referral.telegram.InviteLinks;
import com.kuklin.manageapp.common.TestJson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class VideoUtmControllerTest {

    private final UtmLinkRepository repository = mock(UtmLinkRepository.class);
    private final VideoApiTokenService tokenService = mock(VideoApiTokenService.class);
    private final InviteLinks inviteLinks = mock(InviteLinks.class);
    private final Map<String, UtmLink> links = new HashMap<>();
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        when(tokenService.isValid("good")).thenReturn(true);
        when(repository.findByCode(anyString())).thenAnswer(call -> Optional.ofNullable(links.get(call.<String>getArgument(0))));
        when(repository.save(any())).thenAnswer(call -> {
            UtmLink link = call.getArgument(0);
            links.put(link.getCode(), link);
            return link;
        });
        when(inviteLinks.buildBotUrl(anyString())).thenAnswer(call -> "https://t.me/bot?start=" + call.getArgument(0));
        UtmService utmService = new UtmService(repository, mock(UtmClickRepository.class), mock(UtmAttributionRepository.class));
        mvc = MockMvcBuilders.standaloneSetup(new VideoUtmController(tokenService, utmService, inviteLinks))
                .setMessageConverters(new MappingJackson2HttpMessageConverter(TestJson.MAPPER)).build();
    }

    private ResultActions send(String token, String code, String title, String platform, Integer bonusDays) throws Exception {
        return mvc.perform(post("/video/utm").header(VideoController.TOKEN_HEADER, token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(TestJson.MAPPER.writeValueAsString(new VideoUtmController.LinkRequest(code, title, platform, bonusDays))));
    }

    @Test
    void needsToken() throws Exception {
        send("bad", "v28_yt_ru", "Картошка", "youtube", null).andExpect(status().isUnauthorized());
        verifyNoInteractions(repository);
    }

    @Test
    void createsLinkWithDefaultBonusAndRepeatsIt() throws Exception {
        for (int i = 0; i < 2; i++) {
            send("good", "V28_yt_ru", "Картошка", "youtube", null).andExpect(status().isOk())
                    .andExpect(jsonPath("$.url").value("https://t.me/bot?start=v28_yt_ru"))
                    .andExpect(jsonPath("$.bonusDays").value(7));
        }
        verify(repository, times(1)).save(any());
        assertThat(links.get("v28_yt_ru").getOwnerType()).isEqualTo(UtmLink.OwnerType.WEB);
    }

    @Test
    void telegramLinkBelongsToChannelAndBonusCanBeOff() throws Exception {
        send("good", "v28_tg_ru", "Картошка", "telegram", 0).andExpect(status().isOk())
                .andExpect(jsonPath("$.bonusDays").value(0));
        assertThat(links.get("v28_tg_ru").getOwnerType()).isEqualTo(UtmLink.OwnerType.TG_CHANNEL);
    }

    @Test
    void codeOfAnotherLinkIsNotGivenAway() throws Exception {
        send("good", "v14_yt_ru", "Заморозка", "youtube", null).andExpect(status().isOk());
        send("good", "v14_yt_ru", "Джулия", "youtube", null).andExpect(status().isConflict());
    }

    @Test
    void badCodeOrTitleIsRejected() throws Exception {
        for (String code : new String[]{null, "ab", "код", "ref7", "zch5"}) {
            send("good", code, "Картошка", "youtube", null).andExpect(status().isBadRequest());
        }
        send("good", "v28_yt_ru", " ", "youtube", null).andExpect(status().isBadRequest());
        verify(repository, never()).save(any());
    }
}
