/*
 * ESP32 DevKit V1 + MFRC522 RFID Reader (USB Serial)
 * Stationery Shop Management System
 *
 * Wiring (ESP32 WROOM-32 -> RC522):
 *   SDA / SS  -> GPIO 5
 *   SCK       -> GPIO 18
 *   MOSI      -> GPIO 23
 *   MISO      -> GPIO 19
 *   RST       -> GPIO 22
 *   VCC       -> 3.3V (DO NOT connect to 5V)
 *   GND       -> GND
 *
 * Indicator LED:
 *   Green LED -> GPIO 26 (through 220 ohm resistor to GND)
 *
 * Required Arduino Library:
 *   MFRC522 by GithubCommunity (install via Arduino IDE Library Manager)
 *
 * Serial Output Format (9600 baud):
 *   RFID: C169EE66
 */

#include <SPI.h>
#include <MFRC522.h>

constexpr uint8_t RC522_SS_PIN   = 5;
constexpr uint8_t RC522_SCK_PIN  = 18;
constexpr uint8_t RC522_MOSI_PIN = 23;
constexpr uint8_t RC522_MISO_PIN = 19;
constexpr uint8_t RC522_RST_PIN  = 22;
constexpr uint8_t LED_GREEN_PIN  = 26;

constexpr unsigned long SERIAL_BAUD          = 9600;
constexpr unsigned long SAME_CARD_HOLD_MS    = 1200; // Suppresses repeats while card stays on reader
constexpr unsigned long LED_PULSE_MS         = 180;

MFRC522 mfrc522(RC522_SS_PIN, RC522_RST_PIN);

String activeUid = "";
unsigned long lastSeenMs = 0;
unsigned long ledOffAtMs = 0;

String formatUid(const MFRC522::Uid &uid) {
    String result = "";
    result.reserve(uid.size * 2);
    for (byte i = 0; i < uid.size; i++) {
        if (uid.uidByte[i] < 0x10) {
            result += '0';
        }
        result += String(uid.uidByte[i], HEX);
    }
    result.toUpperCase();
    return result;
}

void setup() {
    pinMode(LED_GREEN_PIN, OUTPUT);
    digitalWrite(LED_GREEN_PIN, LOW);

    Serial.begin(SERIAL_BAUD);
    delay(250);

    SPI.begin(RC522_SCK_PIN, RC522_MISO_PIN, RC522_MOSI_PIN, RC522_SS_PIN);
    mfrc522.PCD_Init();
    delay(50);

    Serial.println("STATUS: ESP32_RFID_READY");
}

void loop() {
    unsigned long now = millis();

    // Non-blocking LED turn-off
    if (ledOffAtMs != 0 && (long)(now - ledOffAtMs) >= 0) {
        digitalWrite(LED_GREEN_PIN, LOW);
        ledOffAtMs = 0;
    }

    // Clear active UID hold state once card has been absent past the hold window
    if (activeUid.length() > 0 && (now - lastSeenMs) >= SAME_CARD_HOLD_MS) {
        activeUid = "";
    }

    if (!mfrc522.PICC_IsNewCardPresent()) {
        delay(30);
        return;
    }

    if (!mfrc522.PICC_ReadCardSerial()) {
        delay(30);
        return;
    }

    String uid = formatUid(mfrc522.uid);
    mfrc522.PICC_HaltA();
    mfrc522.PCD_StopCrypto1();

    if (uid.length() == 0) {
        return;
    }

    // Same card still held near the reader: extend hold timer without re-sending
    if (uid == activeUid) {
        lastSeenMs = now;
        return;
    }

    activeUid = uid;
    lastSeenMs = now;

    // Flash green LED on GPIO 26
    digitalWrite(LED_GREEN_PIN, HIGH);
    ledOffAtMs = now + LED_PULSE_MS;

    // Emit formatted UID message over USB Serial
    Serial.print("RFID: ");
    Serial.println(uid);
}
