package org.telegram.fork.ui;

import static org.telegram.messenger.LocaleController.getString;

import android.view.View;

import org.telegram.messenger.R;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.PremiumPreviewFragment;
import org.telegram.ui.Stars.StarsController;
import org.telegram.ui.Stars.StarsIntroActivity;

import java.util.ArrayList;

/** The paid features, one step away from the first settings page. Gifts are deliberately not among them. */
public class ExtrasActivity extends ForkFragment {

    private static final int ID_PREMIUM = 1;
    private static final int ID_STARS = 2;
    private static final int ID_BUSINESS = 3;

    @Override
    protected CharSequence getTitle() {
        return getString(R.string.ForkExtras);
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        // the server switches these off in some regions
        boolean premium = !getMessagesController().premiumFeaturesBlocked();
        if (premium) {
            items.add(UItem.asButton(ID_PREMIUM, R.drawable.settings_premium, getString(R.string.TelegramPremium)));
        }
        if (getMessagesController().starsPurchaseAvailable()) {
            StarsController stars = StarsController.getInstance(currentAccount);
            TL_stars.StarsAmount balance = stars.getBalance();
            items.add(UItem.asButton(ID_STARS, R.drawable.settings_stars, getString(R.string.TelegramStars),
                    stars.balanceAvailable() && balance.amount > 0 ? StarsIntroActivity.formatStarsAmount(balance, 0.85f, ' ') : ""));
        }
        if (premium) {
            items.add(UItem.asButton(ID_BUSINESS, R.drawable.settings_business, getString(R.string.TelegramBusiness)));
        }
        items.add(UItem.asShadow(null));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_PREMIUM) {
            presentFragment(new PremiumPreviewFragment("settings"));
        } else if (item.id == ID_STARS) {
            presentFragment(new StarsIntroActivity());
        } else if (item.id == ID_BUSINESS) {
            presentFragment(new PremiumPreviewFragment(PremiumPreviewFragment.FEATURES_BUSINESS, "settings"));
        }
    }
}
