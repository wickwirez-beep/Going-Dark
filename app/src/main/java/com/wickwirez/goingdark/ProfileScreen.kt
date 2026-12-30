package com.wickwirez.goingdark

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun ProfileScreen(
    initial: Profile,
    canGoBack: Boolean,
    onBack: () -> Unit,
    onSave: (Profile) -> Unit,
    backup: @Composable () -> Unit = {}
) {
    var first by remember { mutableStateOf(initial.first) }
    var middle by remember { mutableStateOf(initial.middle) }
    var last by remember { mutableStateOf(initial.last) }
    var street by remember { mutableStateOf(initial.street) }
    var city by remember { mutableStateOf(initial.city) }
    var st by remember { mutableStateOf(initial.state) }
    var zip by remember { mutableStateOf(initial.zip) }
    var year by remember { mutableStateOf(initial.birthYear) }
    var email by remember { mutableStateOf(initial.email) }
    var phone by remember { mutableStateOf(initial.phone) }
    var others by remember { mutableStateOf(initial.otherNames) }
    var past by remember { mutableStateOf(initial.pastPlaces) }
    var email2 by remember { mutableStateOf(initial.email2) }
    var phone2 by remember { mutableStateOf(initial.phone2) }
    var street2 by remember { mutableStateOf(initial.street2) }
    var city2 by remember { mutableStateOf(initial.city2) }
    var st2 by remember { mutableStateOf(initial.state2) }
    var zip2 by remember { mutableStateOf(initial.zip2) }
    val draft = Profile(
        first.trim(), last.trim(), others.trim(), year.trim(), city.trim(), st.trim(), past.trim(),
        email.trim(), middle.trim(), street.trim(), zip.trim(), phone.trim(),
        email2.trim(), phone2.trim(), street2.trim(), city2.trim(), st2.trim(), zip2.trim()
    )
    BackHandler(enabled = canGoBack) { onBack() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("YOUR DETAILS", color = Cyan, fontSize = 22.sp, fontWeight = FontWeight.Black, fontFamily = Mono)
        Text(
            "Encrypted on this phone and never uploaded. Used only to build the searches, recognise your listings and fill in opt-out forms.",
            color = Dim, fontSize = 13.sp
        )
        Text(
            "New here? After you save, tap RUN SCAN to check about 15 sites automatically. The rest of the list is " +
                "opt-out requests you send from each row. HELP AND GUIDE on the home screen answers the questions you will have.",
            color = Dim, fontSize = 13.sp
        )
        Field(first, { first = it }, "First name")
        Field(middle, { middle = it }, "Middle name or initial (optional)")
        Field(last, { last = it }, "Last name")
        Field(street, { street = it }, "Street address (optional, for forms)")
        Field(city, { city = it }, "Current city")
        Field(st, { st = it.uppercase().take(2) }, "State, 2 letters (TX)")
        Field(
            zip, { v -> zip = v.filter { c -> c.isDigit() || c == '-' }.take(10) },
            "ZIP code (optional, for forms)", KeyboardType.Number
        )
        Field(
            year, { v -> year = v.filter { c -> c.isDigit() }.take(4) },
            "Birth year (sharpens matching)", KeyboardType.Number
        )
        Field(email, { email = it }, "Email for opt-out confirmations", KeyboardType.Email)
        Field(phone, { phone = it }, "Phone (optional, for forms)", KeyboardType.Phone)
        Field(others, { others = it }, "Other names, comma separated (optional)")
        Field(past, { past = it }, "Past places: City, ST; City, ST (optional)")
        Text(
            "EXTRAS (optional). Scans also search the second address. On an opt-out page you can tap a chip to type any of these.",
            color = Dim, fontSize = 13.sp
        )
        Field(email2, { email2 = it }, "Second email", KeyboardType.Email)
        Field(phone2, { phone2 = it }, "Second phone", KeyboardType.Phone)
        Field(street2, { street2 = it }, "Second address: street")
        Field(city2, { city2 = it }, "Second address: city")
        Field(st2, { st2 = it.uppercase().take(2) }, "Second address: state, 2 letters")
        Field(
            zip2, { v -> zip2 = v.filter { c -> c.isDigit() || c == '-' }.take(10) },
            "Second address: ZIP code", KeyboardType.Number
        )
        Button(
            onClick = { onSave(draft) }, enabled = draft.ready,
            modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(10.dp)
        ) {
            Text("SAVE", fontFamily = Mono, fontWeight = FontWeight.Bold)
        }
        backup()
    }
}

@Composable
fun Field(value: String, onChange: (String) -> Unit, hint: String, type: KeyboardType = KeyboardType.Text) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(hint) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type), modifier = Modifier.fillMaxWidth()
    )
}
