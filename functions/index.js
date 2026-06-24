const functions = require('firebase-functions');
const admin = require('firebase-admin');

// Firebase Admin SDK'yı başlatın.
admin.initializeApp();

const db = admin.firestore();
const auth = admin.auth();

exports.cleanGhostAccounts = functions.pubsub.schedule('0 3 * * 0').timeZone('Europe/Istanbul').onRun(async (context) => {
  console.log('Ghost account cleanup function started.');

  let usersToDelete = [];
  let nextPageToken;

  try {
    // Tüm Authentication kullanıcılarını sayfalama ile çekin
    do {
      const listUsersResult = await auth.listUsers(1000, nextPageToken);
      listUsersResult.users.forEach(userRecord => {
        // Kullanıcının e-postası veya telefon numarası varsa işleme dahil et
        if (userRecord.email || userRecord.phoneNumber) {
          usersToDelete.push(userRecord);
        }
      });
      nextPageToken = listUsersResult.pageToken;
    } while (nextPageToken);

    console.log(`Found ${usersToDelete.length} potential users to check.`);

    const deletionPromises = usersToDelete.map(async (userRecord) => {
      let foundInFirestore = false;

      // Firestore'da e-posta ile kullanıcı belgesini kontrol et
      if (userRecord.email) {
        const emailQuerySnapshot = await db.collection('users').where('email', '==', userRecord.email).limit(1).get();
        if (!emailQuerySnapshot.empty) {
          foundInFirestore = true;
        }
      }

      // Eğer e-posta ile bulunamadıysa ve telefon numarası varsa, telefon numarası ile kontrol et
      if (!foundInFirestore && userRecord.phoneNumber) {
        const phoneQuerySnapshot = await db.collection('users').where('phoneNumber', '==', userRecord.phoneNumber).limit(1).get();
        if (!phoneQuerySnapshot.empty) {
          foundInFirestore = true;
        }
      }

      // Firestore'da karşılığı bulunamayan kullanıcıyı sil
      if (!foundInFirestore) {
        console.log(`Deleting ghost user: UID=${userRecord.uid}, Email=${userRecord.email || 'N/A'}, Phone=${userRecord.phoneNumber || 'N/A'}`);
        await auth.deleteUser(userRecord.uid);
        return { uid: userRecord.uid, status: 'deleted' };
      } else {
        return { uid: userRecord.uid, status: 'kept' };
      }
    });

    const results = await Promise.all(deletionPromises);
    const deletedCount = results.filter(r => r.status === 'deleted').length;

    console.log(`Ghost account cleanup finished. Total users checked: ${usersToDelete.length}, Deleted: ${deletedCount}`);

  } catch (error) {
    console.error('Error during ghost account cleanup:', error);
  }

  return null;
});
