package kg.coffeebloom.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin

private enum class BrewNode(val title: String, val photo: String) {
    Beans("Зерно","espresso"), MilkNode("Молоко","latte"), Foam("Пенка","cappuccino"),
    SyrupNode("Сироп","iced_latte"), Sugar("Сахар","brownie"), SizeNode("Размер","cortado")
}

@Composable
private fun brewClock(): State<Float> {
    val motion=altMotionEnabled()
    return produceState(0f,motion) {
        if(motion) {
            val start=withFrameNanos {it}
            while(true) withFrameNanos {value=(it-start)/1_000_000_000f}
        } else value=0f
    }
}

@Composable
internal fun AltCustomizerScreen(
    product: Product, onBack: () -> Unit, onAdd: (CartLine) -> Unit, onCart: () -> Unit,
    usualDrink: CartLine?, onSaveUsual: (CartLine) -> Unit
) {
    var large by rememberSaveable(product.id) { mutableStateOf(false) }
    var milk by rememberSaveable(product.id) { mutableStateOf(Milk.Regular) }
    var syrup by rememberSaveable(product.id) { mutableStateOf(Syrup.None) }
    var sugar by rememberSaveable(product.id) { mutableIntStateOf(0) }
    var beans by rememberSaveable(product.id) { mutableStateOf(CoffeeBeans.House) }
    var foam by rememberSaveable(product.id) { mutableStateOf(FoamLevel.Regular) }
    var node by rememberSaveable(product.id) { mutableStateOf(BrewNode.SizeNode) }
    var ready by rememberSaveable(product.id) { mutableStateOf(false) }
    var added by rememberSaveable(product.id) { mutableStateOf(false) }
    val options=DrinkOptions(large,milk,syrup,sugar,beans,foam)
    val line=CartLine(product.id,options)
    androidx.activity.compose.BackHandler(ready) {ready=false}
    Column(Modifier.fillMaxSize()) {
        AltPageHeader(if(ready) "Back to Brew" else "Brew your ${product.name}", {if(ready)ready=false else onBack()})
        AnimatedContent(ready,Modifier.weight(1f),transitionSpec={
            (fadeIn(altSpring()) + slideInVertically(altSpring()){it/10}) togetherWith fadeOut(altSpring())
        },label="brew preview") { preview ->
            LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(24.dp)) {
                if(preview) {
                    item {
                        Text("${product.name.uppercase()}\n${if(product.category==Category.Cold) "COOL AND READY" else if(product.isDrink) "HOT AND READY" else "FRESH AND READY"}",
                            Modifier.fillMaxWidth().padding(top=16.dp),color=AltStyle.Emerald,fontFamily=DisplayFont,fontSize=40.sp,
                            lineHeight=44.sp,textAlign=TextAlign.Center)
                    }
                    item {
                        AltEntrance {
                            Box(Modifier.fillMaxWidth().height(360.dp),contentAlignment=Alignment.Center) {
                                if(product.isDrink) {
                                    if(product.category==Category.Coffee) BrewSteam(Modifier.align(Alignment.TopCenter).size(144.dp,120.dp))
                                    AltDrinkVessel(product,options,Modifier.align(Alignment.BottomCenter).size(240.dp,300.dp))
                                } else Photo(product.id,Modifier.size(280.dp).clip(AltStyle.Radius))
                            }
                        }
                    }
                    item {
                        Text(line.summary,Modifier.fillMaxWidth(),color=AltStyle.Muted,fontSize=16.sp,textAlign=TextAlign.Center)
                        if(product.category==Category.Coffee) Text("${beans.title} · ${if(product.hasMilk) "Пенка: ${foam.title.lowercase()}" else "Без молока"}",
                            Modifier.fillMaxWidth().padding(top=8.dp),color=AltStyle.Muted,fontSize=14.sp,textAlign=TextAlign.Center)
                    }
                    item {
                        AltButton(if(added) "В корзине · Открыть" else "ORDER NOW · ${som(line.price)}") {
                            if(!added) {onAdd(line);added=true} else onCart()
                        }
                        TextButton({ready=false;added=false},Modifier.fillMaxWidth()) {Text("Brew another cup >",color=AltStyle.Emerald)}
                    }
                } else {
                    if(product.isDrink) {
                        item {
                            Text("Ваш вкус, шаг за шагом",color=AltStyle.Muted,fontSize=14.sp)
                            BrewOrbit(product,options,node) {node=it}
                        }
                        item {
                            AnimatedContent(node,transitionSpec={fadeIn(altSpring()) togetherWith fadeOut(altSpring())},label="ingredient") { active ->
                                Column(Modifier.fillMaxWidth().background(Color.White,AltStyle.Radius).padding(16.dp),
                                    verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                    Text(active.title,color=AltStyle.Ink,fontSize=24.sp,fontWeight=FontWeight.Medium)
                                    when(active) {
                                        BrewNode.Beans -> if(product.category==Category.Coffee) BrewChoices(CoffeeBeans.entries,beans,{it.title}) {beans=it}
                                            else Text("Для этого напитка кофейное зерно не требуется",color=AltStyle.Muted,fontSize=14.sp)
                                        BrewNode.MilkNode -> if(product.hasMilk) BrewChoices(Milk.entries,milk,{it.title + if(it.extra>0) " +${it.extra}" else ""}) {milk=it}
                                            else Text("Этот напиток готовится без молока",color=AltStyle.Muted,fontSize=14.sp)
                                        BrewNode.Foam -> if(product.hasMilk) BrewChoices(FoamLevel.entries,foam,{it.title}) {foam=it}
                                            else Text("Пенка доступна в молочных напитках",color=AltStyle.Muted,fontSize=14.sp)
                                        BrewNode.SyrupNode -> BrewChoices(Syrup.entries,syrup,{it.title + if(it.extra>0) " +${it.extra}" else ""}) {syrup=it}
                                        BrewNode.Sugar -> BrewChoices((0..3).toList(),sugar,{if(it==0) "Без сахара" else "$it порц."}) {sugar=it}
                                        BrewNode.SizeNode -> BrewChoices(listOf(false,true),large,{"${if(it)product.largeVolume else product.volume} мл" + if(it) " +40" else ""}) {large=it}
                                    }
                                }
                            }
                        }
                    } else item {
                        Photo(product.id,Modifier.fillMaxWidth().aspectRatio(1f).clip(AltStyle.Radius))
                    }
                    item {Text(product.details,color=AltStyle.Muted,fontSize=16.sp,lineHeight=24.sp)}
                }
            }
        }
        if (!ready) Column(Modifier.fillMaxWidth().padding(16.dp)) {
            if (product.isDrink) {
                TextButton({ onSaveUsual(line) }, Modifier.align(Alignment.CenterHorizontally)) {
                    Text(if (usualDrink?.key == line.key) "Убрать из «Мой обычный»" else "Сохранить как «Мой обычный»",
                        color = AltStyle.Emerald)
                }
            }
            AltButton("${if (product.isDrink) "Собрать напиток" else "Выбрать десерт"} · ${som(line.price)}") {
                ready = true
                added = false
            }
        }
    }
}

@Composable
private fun <T> BrewChoices(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    LazyRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        items(options) {option->AltChip(label(option),option==selected){onSelect(option)}}
    }
}

@Composable
private fun BrewOrbit(product: Product, options: DrinkOptions, selected: BrewNode, onSelect: (BrewNode) -> Unit) {
    val clock=brewClock()
    val rowStep=96.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    BoxWithConstraints(Modifier.fillMaxWidth().height(rowStep*3+192.dp)) {
        val nodes=remember { BrewNode.entries }
        Canvas(Modifier.matchParentSize()) {
            val phase=clock.value*20f
            val destinations=nodes.mapIndexed { index,_ ->
                Offset(size.width*(if(index%2==0) .21f else .79f), (48.dp+rowStep*(index/2)).toPx())
            }
            fun curve(start: Offset,end: Offset,active: Boolean) {
                val path=Path().apply {
                    moveTo(start.x,start.y)
                    cubicTo(start.x,size.height*.6f,end.x,size.height*.3f,end.x,end.y)
                }
                drawPath(path,AltStyle.Emerald.copy(alpha=if(active) .7f else .2f),
                    style=Stroke(1.5.dp.toPx(),cap=StrokeCap.Round,
                        pathEffect=PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(),6.dp.toPx()),-phase)))
                val sign=if(end.x>start.x) 1 else -1
                drawLine(AltStyle.Emerald.copy(alpha=.4f),end,end+Offset(-sign*8.dp.toPx(),-6.dp.toPx()),1.5.dp.toPx())
            }
            destinations.forEachIndexed { i,start ->
                curve(start,Offset(size.width*.5f,size.height*.72f),nodes[i]==selected)
                if(i<destinations.lastIndex) curve(start,destinations[i+1],false)
            }
        }
        AltDrinkVessel(product,options,Modifier.align(Alignment.BottomCenter).size(200.dp,240.dp))
        nodes.forEachIndexed { i, item ->
            AltEntrance(i,modifier=Modifier.align(if(i%2==0)Alignment.TopStart else Alignment.TopEnd)
                .offset(y=rowStep*(i/2)).width(maxWidth*.42f)) {
                Row(Modifier.fillMaxWidth().graphicsLayer {
                    translationY=sin(clock.value*1.5f+i).toFloat()*3.dp.toPx()
                    rotationZ=sin(clock.value+i).toFloat()*1.5f
                }.clip(RoundedCornerShape(20.dp)).background(if(item==selected)AltStyle.Sage else Color.White)
                    .altTap(selected=item==selected,onClick={onSelect(item)}).padding(8.dp),
                    verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Photo(item.photo,Modifier.size(40.dp).clip(CircleShape))
                    Column(Modifier.weight(1f)) {
                        Text(item.title,color=AltStyle.Ink,fontSize=14.sp,fontWeight=FontWeight.Medium)
                        Text(when(item) {
                            BrewNode.Beans -> if(product.category==Category.Coffee) options.beans.title else "Не нужно"
                            BrewNode.MilkNode -> if(product.hasMilk) options.milk.title else "Без молока"
                            BrewNode.Foam -> if(product.hasMilk) options.foam.title else "Без пенки"
                            BrewNode.SyrupNode -> options.syrup.title
                            BrewNode.Sugar -> if(options.sugar==0) "Без сахара" else "${options.sugar} порц."
                            BrewNode.SizeNode -> "${if(options.large)product.largeVolume else product.volume} мл"
                        },color=AltStyle.Muted,fontSize=12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun AltDrinkVessel(product: Product, options: DrinkOptions, modifier: Modifier) {
    val motion=altMotionEnabled()
    val scale=animateFloatAsState(if(options.large && motion)1.04f else 1f,altSpring(),label="cup volume")
    val foam=animateFloatAsState(when(options.foam){FoamLevel.Light->.04f;FoamLevel.Regular->.09f;FoamLevel.Extra->.16f},altSpring(),label="foam level")
    val milkColor=androidx.compose.animation.animateColorAsState(when {
        product.id=="matcha" -> Color(0xFF819255)
        !product.hasMilk -> Color(0xFF5A3523)
        options.milk==Milk.Oat -> Color(0xFFC5A376)
        options.milk==Milk.Coconut -> Color(0xFFE2CBB1)
        else -> Color(0xFFB7865E)
    },altSpring(),label="milk tone")
    Box(modifier.graphicsLayer {scaleX=scale.value;scaleY=scale.value}
        .semantics {contentDescription="${product.name}, ${if(options.large)product.largeVolume else product.volume} мл, ${options.milk.title}"}) {
        Canvas(Modifier.matchParentSize()) {
            val w=size.width; val h=size.height
            drawOval(AltStyle.Emerald.copy(alpha=.08f),Offset(w*.1f,h*.91f),Size(w*.8f,h*.08f))
            val body=Path().apply {moveTo(w*.14f,h*.15f);lineTo(w*.86f,h*.15f);lineTo(w*.76f,h*.91f);quadraticTo(w*.5f,h*.98f,w*.24f,h*.91f);close()}
            drawPath(body,Brush.horizontalGradient(listOf(Color(0xFFDEDCD4),Color.White,Color(0xFFEAE7DF))))
            val coffee=Path().apply {moveTo(w*.17f,h*.25f);lineTo(w*.83f,h*.25f);lineTo(w*.77f,h*.67f);lineTo(w*.23f,h*.67f);close()}
            drawPath(coffee,Brush.verticalGradient(listOf(milkColor.value.copy(alpha=.85f),milkColor.value)))
            drawOval(if(product.hasMilk)Color(0xFFF2E4CC) else Color(0xFF966641),Offset(w*.15f,h*.18f),Size(w*.7f,h*foam.value))
            val sleeve=Path().apply {moveTo(w*.19f,h*.43f);lineTo(w*.81f,h*.43f);lineTo(w*.77f,h*.73f);quadraticTo(w*.5f,h*.78f,w*.23f,h*.73f);close()}
            drawPath(sleeve,AltStyle.Emerald)
            drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFFE9E8E1),Color.White,Color(0xFFCFD2CA))),
                Offset(w*.1f,h*.1f),Size(w*.8f,h*.08f),cornerRadius=androidx.compose.ui.geometry.CornerRadius(h*.025f))
            drawOval(Color(0xFFF6F4EC),Offset(w*.14f,h*.055f),Size(w*.72f,h*.075f))
        }
        Text("COFFEE\nBLOOM",Modifier.align(Alignment.Center).padding(top=40.dp),color=Color.White,
            fontFamily=DisplayFont,fontSize=24.sp,lineHeight=24.sp,textAlign=TextAlign.Center)
    }
}

@Composable
private fun BrewSteam(modifier: Modifier) {
    val clock=brewClock()
    Canvas(modifier) {
        for(i in 0..2) {
            val drift=sin(clock.value*1.3f+i).toFloat()*12.dp.toPx()
            val x=size.width*(.25f+i*.25f)
            val path=Path().apply {
                moveTo(x,size.height)
                cubicTo(x+drift,size.height*.7f,x-drift,size.height*.4f,x+drift,size.height*.1f)
            }
            drawPath(path,AltStyle.Emerald.copy(alpha=.12f),style=Stroke(3.dp.toPx(),cap=StrokeCap.Round))
        }
    }
}
