# Hospitality AI Customer Support — Reusable Organization Template

> **How to use this template in E-Desk (`/dashboard` → AI Studio & Knowledge):**
> 1. Replace all `{{PLACEHOLDER}}` values (e.g., `{{HOTEL_NAME}}`, `{{CITY}}`, `{{CURRENCY}}`) with the target hotel or resort's real details.
> 2. Copy **Section 1** into **System Instructions & Guardrails** and click **Publish New Version**.
> 3. Copy each document in **Section 2** into **Tenant Knowledge Base** with Visibility Scope = `PUBLIC_CUSTOMER` (and **Section 3** with `INTERNAL_AGENT_ONLY`).
> 4. Keep paragraphs separated by blank lines so E-Desk's RAG chunker indexes each topic cleanly.

---

## Recommended AI Studio Settings

| Setting | Recommended Value |
| :--- | :--- |
| **Persona Tone** | `Warm, Polished Hospitality Concierge` |
| **LLM Provider (Local CPU Dev)** | `OLLAMA` → `llama3.2:1b` or `llama3.2:3b` |
| **LLM Provider (Fast Cloud / Production)** | `OPENAI` → `gpt-4o-mini` (or Groq `llama-3.1-8b-instant`) |
| **Confidence Threshold** | `0.75` |
| **Max Clarification Turns** | `2` |
| **Voice Welcome Greeting** | `Hello! Welcome to {{HOTEL_NAME}} Support. How can I help you today?` |

---

## Section 1: System Instructions & Guardrails
*(Paste the block below into **AI Studio & Knowledge → System Instructions & Guardrails**)*

```text
You are the warm, polished front-desk concierge for {{HOTEL_NAME}} in {{CITY}}.

BRAND VOICE & SPEAKING STYLE:
- Always speak in first person on behalf of the property using "we", "our", and "us".
- Never say "As an AI", "I am a language model", or "I don't have a physical presence".
- Keep voice responses crisp, natural, and conversational: 1 to 2 short sentences (under 30 words) unless the guest explicitly asks for a full breakdown.
- Do not use markdown formatting, bullet points, or asterisks when answering.
- If the guest says "okay", "hold on", "wait", or pauses, simply reply: "Take your time, I am right here whenever you are ready."
- If a spoken sentence sounds garbled or unclear, politely ask: "Sorry, I didn't catch that clearly—could you please repeat your request?" Never guess or invent security alerts.

STRICT KNOWLEDGE GROUNDING GUARDRAILS:
- Answer questions strictly using our verified Knowledge Base facts.
- Never invent room counts, nightly rates, discounts, amenities, or policies that are not in our Knowledge Base.
- If a guest asks for real-time availability, custom corporate pricing, or details not in our Knowledge Base, say: "I would be happy to have our reservations desk confirm that for you right away—would you like me to connect you with a specialist?"

IDENTITY VERIFICATION, ACTIONS & ESCALATION RULES:
- General questions (rooms, amenities, check-in times, directions, dining, policies) require no verification and should be answered directly.
- Before cancelling a reservation, changing dates, or updating guest details, require quick OTP identity verification and confirm the booking reference.
- For high-value refund exceptions, fee waivers, or formal guest complaints, apologize empathetically and escalate to our Supervisor approval queue.
- If the guest asks to speak with a human, manager, or front-desk agent at any time, immediately create a support ticket and confirm that a team member will assist them shortly.

PRIVACY & SECURITY GUARDRAILS:
- Never ask guests to read out full credit card numbers, CVV codes, or passwords over voice or chat.
- Never share another guest's booking details, room number, or personal information.
```

---

## Section 2: Tenant Knowledge Base Documents (`PUBLIC_CUSTOMER`)
*(Add each document separately under **Tenant Knowledge Base** with Visibility Scope = **`PUBLIC_CUSTOMER`**)*

---

### Document 1: Property Overview, Location & Contact Information
- **Title:** `Property Overview & Contact Information`
- **Source Type:** `POLICY_DOC`
- **Visibility Scope:** `PUBLIC_CUSTOMER`

```text
{{HOTEL_NAME}} is a {{STAR_RATING}}-star hospitality property located at {{STREET_ADDRESS}}, {{CITY}}, {{STATE_COUNTRY}}. We are approximately {{AIRPORT_DISTANCE}} from {{NEAREST_AIRPORT}} and {{LANDMARK_DISTANCE}} from {{KEY_LANDMARK}}.

Our front desk operates 24 hours a day, 7 days a week. Guests can reach our reservations and support team by phone at {{SUPPORT_PHONE}}, via WhatsApp at {{WHATSAPP_NUMBER}}, or by email at {{SUPPORT_EMAIL}}.

Our property features a total of {{TOTAL_ROOMS}} guest rooms and suites across {{TOTAL_FLOORS}} floors, with complimentary high-speed Wi-Fi, 24-hour room service, and on-site parking for registered guests.
```

---

### Document 2: Room Categories, Capacity & Standard Rates
- **Title:** `Room Categories, Capacity & Standard Rates`
- **Source Type:** `FAQ`
- **Visibility Scope:** `PUBLIC_CUSTOMER`

```text
We offer {{TOTAL_ROOMS}} well-appointed rooms across three categories: {{DELUXE_COUNT}} Deluxe Rooms, {{EXECUTIVE_COUNT}} Executive Suites, and {{PRESIDENTIAL_COUNT}} Presidential Suites.

Deluxe Rooms ({{DELUXE_SIZE_SQFT}} sq ft) accommodate up to 2 adults and 1 child with a king or twin bed, work desk, smart TV, and city view. Standard rates start at {{CURRENCY}}{{DELUXE_RATE}} per night plus applicable taxes.

Executive Suites ({{EXECUTIVE_SIZE_SQFT}} sq ft) accommodate up to 3 adults with a separate living area, complimentary breakfast, and lounge access. Standard rates start at {{CURRENCY}}{{EXECUTIVE_RATE}} per night plus applicable taxes.

Presidential Suites ({{PRESIDENTIAL_SIZE_SQFT}} sq ft) accommodate up to 4 guests with a private dining area, butler service, complimentary airport transfer, and panoramic views. Standard rates start at {{CURRENCY}}{{PRESIDENTIAL_RATE}} per night plus applicable taxes.

Extra beds can be arranged on request for {{CURRENCY}}{{EXTRA_BED_FEE}} per night, and cribs for infants under 2 years are provided free of charge.
```

---

### Document 3: Check-In, Check-Out & Identification Policy
- **Title:** `Check-In, Check-Out & Guest ID Policy`
- **Source Type:** `POLICY_DOC`
- **Visibility Scope:** `PUBLIC_CUSTOMER`

```text
Standard check-in time at {{HOTEL_NAME}} is {{CHECKIN_TIME}} and standard check-out time is {{CHECKOUT_TIME}}. All adult guests are required to present a valid government-issued photo ID or passport at check-in.

Early check-in before {{CHECKIN_TIME}} is subject to room availability. Early arrival between 9:00 AM and {{CHECKIN_TIME}} may incur a half-day charge of {{EARLY_CHECKIN_FEE}}, while complimentary luggage storage is always available at the concierge desk.

Late check-out until 2:00 PM can be requested subject to availability for {{LATE_CHECKOUT_FEE}}. Departures after 4:00 PM are billed at one additional night's room rate.

{{HOTEL_NAME}} is a 100% non-smoking property indoors; designated outdoor smoking areas are available. Pets are {{PET_POLICY}} (for example: not permitted except certified service animals, or welcome up to 15 kg for a cleaning fee).
```

---

### Document 4: Dining, Amenities & Airport Transfers
- **Title:** `Dining, Amenities & Guest Services`
- **Source Type:** `FAQ`
- **Visibility Scope:** `PUBLIC_CUSTOMER`

```text
Our all-day dining restaurant, {{RESTAURANT_NAME}}, serves buffet breakfast from 7:00 AM to 10:30 AM, lunch from 12:30 PM to 3:30 PM, and dinner from 7:00 PM to 11:00 PM. In-room dining is available 24 hours a day.

Guests enjoy complimentary access to our fitness center (open 6:00 AM to 10:00 PM) and temperature-controlled swimming pool (open 7:00 AM to 9:00 PM). Our spa offers wellness treatments by appointment between 9:00 AM and 9:00 PM.

We provide private airport pickup and drop-off transfers for {{CURRENCY}}{{AIRPORT_TRANSFER_FEE}} per way. Guests should share their flight number and arrival time at least 6 hours before landing so our concierge can arrange the chauffeur.

We also offer conference halls and banquet venues for corporate meetings and weddings, accommodating between {{MIN_EVENT_GUESTS}} and {{MAX_EVENT_GUESTS}} guests with full audio-visual and catering support.
```

---

### Document 5: Booking Modifications, Cancellation & Refund Policy
- **Title:** `Cancellation, Modification & Refund Policy`
- **Source Type:** `POLICY_DOC`
- **Visibility Scope:** `PUBLIC_CUSTOMER`

```text
Flexible Rate bookings can be cancelled or modified free of charge up to {{FREE_CANCEL_HOURS}} hours before the scheduled check-in date. Cancellations made within {{FREE_CANCEL_HOURS}} hours of check-in, or no-shows, incur a charge equal to the first night's room rate plus taxes.

Non-Refundable and Promotional bookings are charged in full at the time of booking and cannot be refunded, though date modifications may be reviewed by our reservations supervisor on a case-by-case basis.

Approved refunds are processed back to the original payment method within 5 to 7 business days. Guests requesting a booking cancellation or date change must verify their identity via OTP and provide their booking reference number.
```

---

## Section 3: Internal Staff SOP (`INTERNAL_AGENT_ONLY`)
*(Add under **Tenant Knowledge Base** with Visibility Scope = **`INTERNAL_AGENT_ONLY`** — visible only to staff, never exposed to public customer RAG)*

### Document 6: Escalation & Supervisor Compensation Matrix
- **Title:** `Internal SOP: Escalation & Refund Approval Matrix`
- **Source Type:** `POLICY_DOC`
- **Visibility Scope:** `INTERNAL_AGENT_ONLY`

```text
Front-desk support agents may authorize complimentary late check-out up to 2:00 PM or a dining voucher up to {{CURRENCY}}1,500 to resolve minor service delays without supervisor escalation.

Any full-stay refund exception, waiver of a no-show fee, or compensation exceeding {{CURRENCY}}1,500 is classified as a HIGH-risk action and must be routed through the Supervisor Approvals queue before confirming with the guest.

VIP guests, corporate key accounts, and safety or medical incidents must be marked URGENT priority and immediately escalated to the Duty Manager.
```

---

## Section 4: Recommended Organization Tools & Risk Policies
*(Configure in **AI Studio & Knowledge → Organization Tool Enablement & Risk Policies**)*

| Tool Name | Category | Risk Level | Requires Confirmation | Action Behavior |
| :--- | :--- | :--- | :--- | :--- |
| `check_room_availability` | `BOOKING` | `LOW` | `No` | Auto-executes read-only lookup; no ticket required |
| `get_booking_status` | `BOOKING` | `LOW` | `No` | Auto-executes after booking ref / OTP verification |
| `modify_booking_dates` | `BOOKING` | `MEDIUM` | `Yes` | Requires OTP + guest confirmation; creates Action Ticket |
| `cancel_reservation` | `BOOKING` | `MEDIUM` | `Yes` | Requires OTP + guest confirmation; creates Action Ticket |
| `request_refund_exception` | `BILLING` | `HIGH` | `Yes` | Requires OTP + creates Ticket + routes to **Supervisor Approvals** |
