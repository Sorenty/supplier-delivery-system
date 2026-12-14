package org.example.delivery;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class DeliveryStoreTest {
 @Test void validTransitions(){assertEquals(2,DeliveryStore.nextVersion(1,"IN_TRANSIT"));assertEquals(3,DeliveryStore.nextVersion(2,"DELIVERED"));}
 @Test void rejectsSkippingOrGoingBack(){assertEquals(-1,DeliveryStore.nextVersion(1,"DELIVERED"));assertEquals(-1,DeliveryStore.nextVersion(3,"IN_TRANSIT"));}
}