package com.example.askfaculty.presentation.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.askfaculty.core.ui.components.AskFacultyButton
import com.example.askfaculty.core.ui.components.ErrorBanner
import com.example.askfaculty.core.util.Constants
import com.example.askfaculty.domain.model.OfficeHour
import com.example.askfaculty.domain.model.User
import com.example.askfaculty.ui.theme.AskFacultyRadius
import com.example.askfaculty.ui.theme.AskFacultySpacing

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RegisterScreen(
    initialIsFaculty: Boolean = false,
    onRegisterSuccess: (User) -> Unit,
    onBackToLogin: () -> Unit,
    viewModel: AuthViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current

    var selectedTab by remember(initialIsFaculty) { mutableStateOf(if (initialIsFaculty) 1 else 0) } // 0 = Student, 1 = Faculty
    var name by remember { mutableStateOf("") }
    var studentId by remember { mutableStateOf("") }
    var facultyId by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var department by remember { mutableStateOf(Constants.DEPARTMENTS.first()) }
    var departmentExpanded by remember { mutableStateOf(false) }
    var academicYear by remember { mutableStateOf("3rd Year") }
    var designation by remember { mutableStateOf("Assistant Professor") }
    val selectedSubjects = remember { mutableStateListOf<String>() }
    val customSubjects = remember { mutableStateListOf<String>() }
    val availableSubjects = remember(department, customSubjects.size) {
        (Constants.subjectsForDepartment(department) + customSubjects).distinct()
    }
    var customSubject by remember { mutableStateOf("") }

    val officeHours = remember { mutableStateListOf<OfficeHour>() }
    val days = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday")
    val timeSlots = listOf(
        "09:00 AM", "10:00 AM", "11:00 AM", "12:00 PM",
        "01:00 PM", "02:00 PM", "03:00 PM", "04:00 PM", "05:00 PM",
    )
    var slotDay by remember { mutableStateOf("Monday") }
    var slotStart by remember { mutableStateOf("10:00 AM") }
    var slotEnd by remember { mutableStateOf("12:00 PM") }
    var dayExpanded by remember { mutableStateOf(false) }
    var startExpanded by remember { mutableStateOf(false) }
    var endExpanded by remember { mutableStateOf(false) }

    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    var yearExpanded by remember { mutableStateOf(false) }
    val years = listOf("1st Year", "2nd Year", "3rd Year", "Final Year", "Postgraduate")
    var designationExpanded by remember { mutableStateOf(false) }
    val designations = listOf("Assistant Professor", "Associate Professor", "Professor", "Professor & HOD", "Lecturer")

    LaunchedEffect(uiState.isRegistrationSuccess, uiState.user) {
        if (uiState.isRegistrationSuccess && uiState.user != null) {
            onRegisterSuccess(uiState.user!!)
            viewModel.clearRegistrationSuccess()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (selectedTab == 0) "Student Registration" else "Faculty Registration", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBackToLogin) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = AskFacultySpacing.xl, vertical = AskFacultySpacing.lg),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(AskFacultyRadius.xl),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = androidx.compose.ui.graphics.SolidColor(
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                        )
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(AskFacultySpacing.xl),
                    ) {
                        androidx.compose.material3.TabRow(
                            selectedTabIndex = selectedTab,
                            containerColor = Color.Transparent,
                        ) {
                            androidx.compose.material3.Tab(
                                selected = selectedTab == 0,
                                onClick = { selectedTab = 0; viewModel.clearError() },
                                text = { Text("Student", fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Normal) },
                            )
                            androidx.compose.material3.Tab(
                                selected = selectedTab == 1,
                                onClick = { selectedTab = 1; viewModel.clearError() },
                                text = { Text("Faculty", fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Normal) },
                            )
                        }

                        Spacer(Modifier.height(AskFacultySpacing.lg))

                        Text(
                            text = if (selectedTab == 0) "Create Student Account" else "Create Faculty Account",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = if (selectedTab == 0) "Join your college academic doubt network" else "Register to answer student doubts & host communities",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Spacer(Modifier.height(AskFacultySpacing.lg))

                        // Full Name
                        OutlinedTextField(
                            value = name,
                            onValueChange = { name = it; viewModel.clearError() },
                            label = { Text("Full Name") },
                            placeholder = { Text("e.g. Aarav Sharma") },
                            leadingIcon = { Icon(Icons.Default.Person, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                        )

                        Spacer(Modifier.height(AskFacultySpacing.md))

                        // Student ID or Faculty ID
                        if (selectedTab == 0) {
                            OutlinedTextField(
                                value = studentId,
                                onValueChange = { studentId = it.uppercase(); viewModel.clearError() },
                                label = { Text("Student ID / College Roll No") },
                                placeholder = { Text("e.g. 22CS104") },
                                leadingIcon = { Icon(Icons.Default.School, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                            )
                        } else {
                            OutlinedTextField(
                                value = facultyId,
                                onValueChange = { input ->
                                    facultyId = input.filter { it.isDigit() }.take(5)
                                    viewModel.clearError()
                                },
                                label = { Text("Faculty ID (5 digits)") },
                                placeholder = { Text("e.g. 10245") },
                                leadingIcon = { Icon(Icons.Default.Badge, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                            )
                        }

                        Spacer(Modifier.height(AskFacultySpacing.md))

                        // Email
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it; viewModel.clearError() },
                            label = { Text("College Email Address") },
                            placeholder = { Text("student@askfaculty.edu") },
                            leadingIcon = { Icon(Icons.Default.Email, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                        )

                        Spacer(Modifier.height(AskFacultySpacing.md))

                        // Department / Branch Dropdown
                        ExposedDropdownMenuBox(
                            expanded = departmentExpanded,
                            onExpandedChange = { departmentExpanded = it },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            OutlinedTextField(
                                value = department,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Department / Branch") },
                                leadingIcon = { Icon(Icons.Default.Badge, contentDescription = null) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = departmentExpanded) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .menuAnchor(),
                            )
                            ExposedDropdownMenu(
                                expanded = departmentExpanded,
                                onDismissRequest = { departmentExpanded = false },
                            ) {
                                Constants.DEPARTMENTS.forEach { dept ->
                                    DropdownMenuItem(
                                        text = { Text(dept) },
                                        onClick = {
                                            if (department != dept) {
                                                department = dept
                                                val allowed = (Constants.subjectsForDepartment(dept) + customSubjects).toSet()
                                                selectedSubjects.removeAll { it !in allowed }
                                                viewModel.clearError()
                                            }
                                            departmentExpanded = false
                                        },
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(AskFacultySpacing.md))

                        // Academic Year (Student) or Designation (Faculty)
                        if (selectedTab == 0) {
                            ExposedDropdownMenuBox(
                                expanded = yearExpanded,
                                onExpandedChange = { yearExpanded = it },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                OutlinedTextField(
                                    value = academicYear,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("Academic Year") },
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = yearExpanded) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .menuAnchor(),
                                )
                                ExposedDropdownMenu(
                                    expanded = yearExpanded,
                                    onDismissRequest = { yearExpanded = false },
                                ) {
                                    years.forEach { y ->
                                        DropdownMenuItem(
                                            text = { Text(y) },
                                            onClick = {
                                                academicYear = y
                                                yearExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        } else {
                            ExposedDropdownMenuBox(
                                expanded = designationExpanded,
                                onExpandedChange = { designationExpanded = it },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                OutlinedTextField(
                                    value = designation,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("Designation") },
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = designationExpanded) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .menuAnchor(),
                                )
                                ExposedDropdownMenu(
                                    expanded = designationExpanded,
                                    onDismissRequest = { designationExpanded = false },
                                ) {
                                    designations.forEach { d ->
                                        DropdownMenuItem(
                                            text = { Text(d) },
                                            onClick = {
                                                designation = d
                                                designationExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (selectedTab == 1) {
                            Spacer(Modifier.height(AskFacultySpacing.lg))
                            Text(
                                text = "Subjects Taught",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(AskFacultySpacing.xs))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(AskFacultySpacing.xs),
                                verticalArrangement = Arrangement.spacedBy(AskFacultySpacing.xs),
                            ) {
                                availableSubjects.forEach { subject ->
                                    val isSelected = subject in selectedSubjects
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = {
                                            if (isSelected) selectedSubjects.remove(subject) else selectedSubjects.add(subject)
                                            viewModel.clearError()
                                        },
                                        label = { Text(subject, style = MaterialTheme.typography.labelMedium) },
                                    )
                                }
                            }
                            Spacer(Modifier.height(AskFacultySpacing.sm))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AskFacultySpacing.xs),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                OutlinedTextField(
                                    value = customSubject,
                                    onValueChange = { customSubject = it },
                                    label = { Text("Add another subject") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = {
                                        val trimmed = customSubject.trim()
                                        if (trimmed.isNotBlank()) {
                                            if (trimmed !in customSubjects) customSubjects.add(trimmed)
                                            if (trimmed !in selectedSubjects) selectedSubjects.add(trimmed)
                                            customSubject = ""
                                            viewModel.clearError()
                                        }
                                    },
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "Add subject")
                                }
                            }

                            Spacer(Modifier.height(AskFacultySpacing.lg))
                            Text(
                                text = "Free Time Slots (Office Hours)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(AskFacultySpacing.xs))
                            if (officeHours.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(AskFacultySpacing.xs),
                                    verticalArrangement = Arrangement.spacedBy(AskFacultySpacing.xs),
                                ) {
                                    officeHours.forEach { slot ->
                                        InputChip(
                                            selected = true,
                                            onClick = { officeHours.remove(slot) },
                                            label = { Text("${slot.day} • ${slot.startTime} - ${slot.endTime}") },
                                            trailingIcon = {
                                                Icon(
                                                    Icons.Default.Close,
                                                    contentDescription = "Remove slot",
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            },
                                        )
                                    }
                                }
                                Spacer(Modifier.height(AskFacultySpacing.sm))
                            }
                            ExposedDropdownMenuBox(
                                expanded = dayExpanded,
                                onExpandedChange = { dayExpanded = it },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                OutlinedTextField(
                                    value = slotDay,
                                    onValueChange = {},
                                    readOnly = true,
                                    label = { Text("Day") },
                                    leadingIcon = { Icon(Icons.Default.Schedule, contentDescription = null) },
                                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = dayExpanded) },
                                    modifier = Modifier.fillMaxWidth().menuAnchor(),
                                )
                                ExposedDropdownMenu(
                                    expanded = dayExpanded,
                                    onDismissRequest = { dayExpanded = false },
                                ) {
                                    days.forEach { d ->
                                        DropdownMenuItem(
                                            text = { Text(d) },
                                            onClick = { slotDay = d; dayExpanded = false },
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(AskFacultySpacing.sm))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(AskFacultySpacing.sm),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                ExposedDropdownMenuBox(
                                    expanded = startExpanded,
                                    onExpandedChange = { startExpanded = it },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    OutlinedTextField(
                                        value = slotStart,
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text("From") },
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = startExpanded) },
                                        modifier = Modifier.fillMaxWidth().menuAnchor(),
                                    )
                                    ExposedDropdownMenu(
                                        expanded = startExpanded,
                                        onDismissRequest = { startExpanded = false },
                                    ) {
                                        timeSlots.forEach { t ->
                                            DropdownMenuItem(
                                                text = { Text(t) },
                                                onClick = { slotStart = t; startExpanded = false },
                                            )
                                        }
                                    }
                                }
                                ExposedDropdownMenuBox(
                                    expanded = endExpanded,
                                    onExpandedChange = { endExpanded = it },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    OutlinedTextField(
                                        value = slotEnd,
                                        onValueChange = {},
                                        readOnly = true,
                                        label = { Text("To") },
                                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = endExpanded) },
                                        modifier = Modifier.fillMaxWidth().menuAnchor(),
                                    )
                                    ExposedDropdownMenu(
                                        expanded = endExpanded,
                                        onDismissRequest = { endExpanded = false },
                                    ) {
                                        timeSlots.forEach { t ->
                                            DropdownMenuItem(
                                                text = { Text(t) },
                                                onClick = { slotEnd = t; endExpanded = false },
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(AskFacultySpacing.xs))
                            OutlinedButton(
                                onClick = {
                                    val newSlot = OfficeHour(day = slotDay, startTime = slotStart, endTime = slotEnd)
                                    if (newSlot !in officeHours) {
                                        officeHours.add(newSlot)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(AskFacultySpacing.xs))
                                Text("Add Free Time Slot")
                            }
                        }

                        Spacer(Modifier.height(AskFacultySpacing.md))

                        // Password
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it; viewModel.clearError() },
                            label = { Text("Password (min 6 characters)") },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                            trailingIcon = {
                                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Icon(
                                        imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                        contentDescription = null,
                                    )
                                }
                            },
                            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(onNext = { focusManager.moveFocus(FocusDirection.Down) }),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Spacer(Modifier.height(AskFacultySpacing.md))

                        // Confirm Password
                        OutlinedTextField(
                            value = confirmPassword,
                            onValueChange = { confirmPassword = it; viewModel.clearError() },
                            label = { Text("Confirm Password") },
                            leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = {
                                focusManager.clearFocus()
                                if (selectedTab == 0) {
                                    viewModel.registerStudent(name, studentId, email, department, academicYear, password, confirmPassword)
                                } else {
                                    viewModel.registerFaculty(
                                        name, facultyId, email, department, designation,
                                        selectedSubjects.toList(), officeHours.toList(), password, confirmPassword,
                                    )
                                }
                            }),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        // Error Banner
                        AnimatedVisibility(
                            visible = uiState.error != null,
                            enter = fadeIn(),
                            exit = fadeOut(),
                        ) {
                            Column {
                                Spacer(Modifier.height(AskFacultySpacing.md))
                                ErrorBanner(message = uiState.error ?: "", onDismiss = viewModel::clearError)
                            }
                        }

                        Spacer(Modifier.height(AskFacultySpacing.xl))

                        AskFacultyButton(
                            text = if (selectedTab == 0) "Register as Student" else "Register as Faculty",
                            onClick = {
                                focusManager.clearFocus()
                                if (selectedTab == 0) {
                                    viewModel.registerStudent(name, studentId, email, department, academicYear, password, confirmPassword)
                                } else {
                                    viewModel.registerFaculty(
                                        name, facultyId, email, department, designation,
                                        selectedSubjects.toList(), officeHours.toList(), password, confirmPassword,
                                    )
                                }
                            },
                            isLoading = uiState.isLoading,
                            enabled = name.isNotBlank() &&
                                (if (selectedTab == 0) studentId.isNotBlank() else facultyId.length == 5 && selectedSubjects.isNotEmpty()) &&
                                email.isNotBlank() &&
                                password.length >= 6,
                        )

                        Spacer(Modifier.height(AskFacultySpacing.md))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Already registered?", style = MaterialTheme.typography.bodySmall)
                            TextButton(onClick = onBackToLogin) {
                                Text("Sign In", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(AskFacultySpacing.xl))
            }
        }
    }
}
