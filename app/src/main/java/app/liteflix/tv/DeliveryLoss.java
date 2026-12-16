package app.liteflix.tv;

import java.io.IOException;

/** Only a first-party data source may raise this typed outage and supply a non-blocking
 * signal. Raw HTTP errors, missing assets, decoder errors and rights never imply offline. */
final class DeliveryLoss extends IOException {
    interface Signal { boolean available(); }
    final Signal signal;

    DeliveryLoss(Signal signal) {
        super("delivery-interrupted");
        if(signal==null)throw new IllegalArgumentException("readiness");
        this.signal=signal;
    }

    static DeliveryLoss from(Throwable error) {
        for(int depth=0;depth<8 && error!=null;depth++,error=error.getCause())
            if(error instanceof DeliveryLoss)return (DeliveryLoss)error;
        return null;
    }
}
